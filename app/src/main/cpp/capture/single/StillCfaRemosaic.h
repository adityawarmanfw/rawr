#pragma once
#include <android/log.h>

#include <algorithm>
#include <array>
#include <chrono>
#include <optional>
#include <stdexcept>
#include <thread>

#include "capture/BlockRemosaicGpu.h"
#include "capture/ReducedRawMetadata.h"
#include "imaging/CfaRemosaic.h"
#include "imaging/QuadConvert.h"
#include "imaging/QuadDisparity.h"
#include "imaging/QuadGainField.h"
#include "imaging/QuadHotPixel.h"
#include "imaging/RawSnapshot.h"

namespace rawrcam::capture {
// The photo remosaic quality a lens asked for (cfaPhotoQuality: 3 Detail, 4 Detail+ = Detail and the chroma
// stage; 1 Standard and 2 High only from internal callers). Detail is quad only: 4x4 lenses run High.
inline imaging::CfaRemosaicQuality photoRemosaicQuality(const metadata::CameraContextMetadata& context) {
    using Q = imaging::CfaRemosaicQuality;
    const Q quality = context.cfaPhotoQuality >= 3u ? Q::Detail : context.cfaPhotoQuality == 2u ? Q::High : Q::Standard;
    return quality == Q::Detail && context.cfaBlock != 2u ? Q::High : quality;
}
// Detail+: Detail followed by the chroma stage (imaging/QuadConvert.h): red and blue sites rebuilt from Detail's
// green and the smooth colour ratio where the colour is smooth, the colour dots of aliased thin lines pulled back.
// Less colour noise and no thin-line false colour at Detail's detail (green sites stay Detail's); quad only.
inline bool photoThinStage(const metadata::CameraContextMetadata& context) {
    return context.cfaPhotoQuality == 4u && photoRemosaicQuality(context) == imaging::CfaRemosaicQuality::Detail;
}
inline const char* remosaicQualityName(imaging::CfaRemosaicQuality quality) {
    return quality == imaging::CfaRemosaicQuality::Detail ? "detail"
           : quality == imaging::CfaRemosaicQuality::High ? "high"
                                                          : "standard";
}
inline const char* photoRemosaicName(const metadata::CameraContextMetadata& context) {
    return photoThinStage(context) ? "detail+" : remosaicQualityName(photoRemosaicQuality(context));
}
// A quad lens with "Correct per-position response" (photoPhaseFit): the
// sensor's per-position gain field, fitted from this frame (QuadGainField.h)
// unless `cache` already holds one; a burst passes the same cache for every
// frame, so it fits once (the field belongs to the sensor, not the scene).
inline std::optional<imaging::QuadGainField> quadGainFieldFor(const std::vector<uint8_t>& raw16, uint32_t width,
                                                              uint32_t height,
                                                              const metadata::CameraContextMetadata& context,
                                                              float black, float white,
                                                              std::optional<imaging::QuadGainField>* cache) {
    if (!context.photoPhaseFit || context.cfaBlock != 2u) return std::nullopt;
    if (cache && *cache) return *cache;
    if (!(white > black)) white = context.baselineWhiteLevel;
    const auto start = std::chrono::steady_clock::now();
    const uint32_t threads = std::clamp(std::thread::hardware_concurrency(), 1u, 8u);
    auto field = imaging::fitQuadGainField(reinterpret_cast<const uint16_t*>(raw16.data()), width, height, black,
                                           white, threads);
    [[maybe_unused]] const long long us =
        std::chrono::duration_cast<std::chrono::microseconds>(std::chrono::steady_clock::now() - start).count();
    __android_log_print(ANDROID_LOG_INFO, "RawrCamNative",
                        "QUAD_GAIN_FIELD active=%d deviation=%.3f%% noise=%.3f%% pixel_noise=%.3f*level+%.2f fit_us=%lld",
                        field.active ? 1 : 0, 100.0f * field.deviation, 100.0f * field.noise, field.noiseSlope,
                        field.noiseFloor, us);
    if (cache) *cache = field;
    return field;
}
// A quad lens with "Correct per-position response" also gets the phase-detect
// disparity correction (QuadDisparity.h): the same sensors put one lens over
// each 2x2 block, and on a soft edge the halves of a block disagree.
inline bool quadDisparityFor(const metadata::CameraContextMetadata& context) {
    return context.photoPhaseFit && context.cfaBlock == 2u;
}
// Remosaics one block-CFA RAW16 buffer to Bayer in place: on the GPU when the
// caller holds a BlockRemosaicGpu that supports the lens, otherwise (or when
// the GPU run throws) on the CPU. Returns true when the GPU did it. `white` is
// the raw white level (for the gain field; 0 = the lens baseline).
inline bool remosaicBlockCfaBuffer(std::vector<uint8_t>& raw16, uint32_t width, uint32_t height,
                                   const metadata::CameraContextMetadata& context, const std::array<float, 4>& black,
                                   BlockRemosaicGpu* gpu, float white = 0.0f,
                                   std::optional<imaging::QuadGainField>* fieldCache = nullptr) {
    const auto quality = photoRemosaicQuality(context);
    const float blackMean = 0.25f * (black[0] + black[1] + black[2] + black[3]);
    const auto field = quadGainFieldFor(raw16, width, height, context, blackMean, white, fieldCache);
    const imaging::QuadGainField* activeField = field && field->active ? &*field : nullptr;
    const bool disparity = quadDisparityFor(context);
    const bool thinStage = photoThinStage(context) && width % 4 == 0 && height % 4 == 0 && width >= 32 && height >= 32;
    if (gpu && BlockRemosaicGpu::supports(context.cfaBlock, quality)) {
        try {
            gpu->run(raw16, context.cfaBlock, context.rawPreviewCfa, quality, blackMean, field ? &*field : nullptr,
                     disparity, thinStage);
            return true;
        } catch (const BlockRemosaicGpu::PartialFailure&) {
            throw;  // some rows are already Bayer: the CPU path must not run over them
        } catch (const std::exception& e) {
            __android_log_print(ANDROID_LOG_WARN, "RawrCamNative", "BLOCK_REMOSAIC_GPU_FALLBACK error=%s", e.what());
        }
    }
    // All cores: 12 MP takes ~115 ms (Standard) / ~140-175 ms (High) at 8 threads on V2562.
    const uint32_t threads = std::clamp(std::thread::hardware_concurrency(), 1u, 8u);
    if (activeField)
        imaging::applyQuadGainField(reinterpret_cast<uint16_t*>(raw16.data()), width, height, blackMean, *activeField,
                                    threads);
    if (disparity)
        imaging::correctQuadDisparity(reinterpret_cast<uint16_t*>(raw16.data()), width, height, context.rawPreviewCfa,
                                      blackMean, field ? field->noiseSlope : 0.0f, field ? field->noiseFloor : 0.0f,
                                      threads);
    std::vector<uint8_t> quad;
    if (thinStage) quad = raw16;  // the corrected quad the stage reads
    imaging::remosaicBlockCfa(raw16, width, height, context.cfaBlock, context.rawPreviewCfa, threads, quality, 1.0f,
                              blackMean);
    if (thinStage) {
        std::vector<uint8_t> out(raw16.size());
        imaging::quadConvert(reinterpret_cast<const uint16_t*>(quad.data()), reinterpret_cast<const uint16_t*>(raw16.data()),
                             reinterpret_cast<uint16_t*>(out.data()), width, height, context.rawPreviewCfa, blackMean,
                             field ? field->noiseSlope : 0.0f, field ? field->noiseFloor : 0.0f, threads);
        raw16.swap(out);
    }
    return false;
}
// Quad merge (FrozenBurst::quadMerge; a quad lens with the per-position correction): the frame stays quad. The gain
// field (fitted once per burst into `fieldCache`; its noise model also drives the hot pixel tests), the disparity
// correction when `disparity` and the per-frame hot pixel repair (imaging/QuadHotPixel.h) are applied in place, on the
// GPU when `gpu` can. `candidates` receives the relaxed test's pixels for imaging::steadyQuadDefects. Returns true when
// the GPU did it.
// `disparity` follows the lens's own "Correct per-position response" (quadDisparityFor), not the merge's forced one: on
// a sensor without one lens per 2x2 block the correction reads ordinary edge detail as disparity and flattens the
// blocks along edges (X300 Ultra main: the edges' within-block split -27%), which the merge keeps as 2-px stair steps
// and beads in the JPEG and the merged DNG (tmp/qmart/syn).
inline bool quadOutBlockCfaBuffer(std::vector<uint8_t>& raw16, uint32_t width, uint32_t height,
                                  const metadata::CameraContextMetadata& context, const std::array<float, 4>& black,
                                  BlockRemosaicGpu* gpu, float white, std::optional<imaging::QuadGainField>* fieldCache,
                                  std::vector<uint32_t>* candidates, bool disparity) {
    if (context.cfaBlock != 2u || !context.photoPhaseFit) throw std::invalid_argument("quad_out_needs_quad_phase_fit");
    const float blackMean = 0.25f * (black[0] + black[1] + black[2] + black[3]);
    const auto field = quadGainFieldFor(raw16, width, height, context, blackMean, white, fieldCache);
    if (gpu) {
        try {
            BlockRemosaicGpu::QuadOut quadOut;
            quadOut.candidates = candidates;
            gpu->run(raw16, 2u, context.rawPreviewCfa, imaging::CfaRemosaicQuality::Detail, blackMean,
                     field ? &*field : nullptr, disparity, false, &quadOut);
            return true;
        } catch (const BlockRemosaicGpu::PartialFailure&) {
            throw;  // some rows are already corrected: the CPU path must not run over them
        } catch (const std::exception& e) {
            __android_log_print(ANDROID_LOG_WARN, "RawrCamNative", "QUAD_OUT_GPU_FALLBACK error=%s", e.what());
        }
    }
    const uint32_t threads = std::clamp(std::thread::hardware_concurrency(), 1u, 8u);
    auto* raw = reinterpret_cast<uint16_t*>(raw16.data());
    const float slope = field ? field->noiseSlope : 0.0f, floor = field ? field->noiseFloor : 0.0f;
    if (field && field->active) imaging::applyQuadGainField(raw, width, height, blackMean, *field, threads);
    if (disparity)
        imaging::correctQuadDisparity(raw, width, height, context.rawPreviewCfa, blackMean, slope, floor, threads);
    const auto strict = imaging::findQuadHotPixels(raw, width, height, blackMean, slope, floor, 1.0f, threads);
    if (candidates) {
        imaging::QuadHotOptions relaxed;
        relaxed.sigmas = 4.0f;  // raw_remosaic.comp HOT_RELAXED
        *candidates = imaging::findQuadHotPixels(raw, width, height, blackMean, slope, floor, 1.0f, threads, relaxed);
    }
    imaging::repairQuadPixels(raw, width, strict);
    return false;
}
// Quad merge: the Bayer base, remosaiced from the burst's reference as the journal holds it (gain field, disparity
// where the lens has it, and hot pixels already corrected by quadOutBlockCfaBuffer). Always Detail, whatever the lens's photo remosaic: no
// chroma stage, the colour stays the sensor's. The caller knows the frames are quad (MultiframeTuning::quadMerge): a
// journaled context does not keep cfaBlock, only the colour order (rawPreviewCfa). Returns true when the GPU did it.
inline bool quadMergeBayerBase(std::vector<uint8_t>& raw16, uint32_t width, uint32_t height,
                               const metadata::CameraContextMetadata& context, float blackMean,
                               BlockRemosaicGpu* gpu) {
    if (width % 4u || height % 4u) throw std::invalid_argument("quad_base_size");
    constexpr auto kDetail = imaging::CfaRemosaicQuality::Detail;
    if (gpu) {
        try {
            gpu->run(raw16, 2u, context.rawPreviewCfa, kDetail, blackMean);
            return true;
        } catch (const BlockRemosaicGpu::PartialFailure&) {
            throw;  // some rows are already Bayer: the CPU path must not run over them
        } catch (const std::exception& e) {
            __android_log_print(ANDROID_LOG_WARN, "RawrCamNative", "QUAD_BASE_GPU_FALLBACK error=%s", e.what());
        }
    }
    const uint32_t threads = std::clamp(std::thread::hardware_concurrency(), 1u, 8u);
    imaging::remosaicBlockCfa(raw16, width, height, 2u, context.rawPreviewCfa, threads, kDetail, 1.0f, blackMean);
    return false;
}
// A block-CFA lens (CameraContextMetadata::cfaBlock > 1) hands stills over as
// the block mosaic; remosaic the copy to Bayer before anything (journal, DNG,
// develop) reads it, like ingress does for the viewfinder. `gpu` (optional)
// does it on the GPU.
inline void remosaicBlockCfaStill(imaging::RawSnapshot& frame, BlockRemosaicGpu* gpu = nullptr) {
    const auto& context = frame.metadata.cameraContext;
    if (!context || context->cfaBlock <= 1u || reducedRawRequested(*context)) return;
    const auto start = std::chrono::steady_clock::now();
    [[maybe_unused]] const bool onGpu = remosaicBlockCfaBuffer(frame.raw16, frame.width, frame.height, *context,
                                              frame.metadata.blackLevelPhysicalRggb, gpu,
                                              frame.metadata.effectiveWhiteLevel);
    [[maybe_unused]] const long long ms =
        std::chrono::duration_cast<std::chrono::milliseconds>(std::chrono::steady_clock::now() - start).count();
    __android_log_print(ANDROID_LOG_INFO, "RawrCamNative",
                        "STILL_CFA_REMOSAIC requestId=%llu raw=%ux%u block=%u quality=%s disparity=%d gpu=%d ms=%lld",
                        static_cast<unsigned long long>(frame.requestId), frame.width, frame.height, context->cfaBlock,
                        photoRemosaicName(*context), quadDisparityFor(*context) ? 1 : 0,
                        onGpu ? 1 : 0, ms);
}
}  // namespace rawrcam::capture
