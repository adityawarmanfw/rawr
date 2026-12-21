#pragma once

#include <cmath>

#include "metadata/FrameMetadataSnapshot.h"
#include "raw_denoise/DenoisePipeline.hpp"

namespace rawrcam::develop::rendered {

// Resolves the profiled-denoise noise model from a frame snapshot: green S,O
// from SENSOR_NOISE_PROFILE (CFA-aware channel pick, row-major 2x2 order)
// mapped with the demosaic normalization (physical-RGGB black + effective
// white, the same values Rcd/Vng still processors normalize with). Returns
// false (a/b untouched) when the profile is missing or invalid — callers
// force strength 0 instead of hallucinating a model.
inline bool resolveDenoiseNoise(const metadata::FrameMetadataSnapshot& metadata, float& a, float& b) {
    if (!metadata.cameraContext) return false;
    const float black = (metadata.blackLevelPhysicalRggb[1] + metadata.blackLevelPhysicalRggb[2]) * 0.5f;
    return raw_denoise::GreenNoiseToNormalized(metadata.sensorNoiseProfile.data(), metadata.sensorNoiseProfile.size(),
                                               metadata.cameraContext->rawPreviewCfa, black,
                                               metadata.effectiveWhiteLevel, a, b);
}

// The frame noise profile's green dark / shot ratio (b / a, as the profile states it: Camera2 and DNG profiles are on the normalized signal);
// 0 when missing. Only the ratio is used (it does not depend on the units): it anchors the chroma denoise's ceiling on its measured model.
inline float noiseProfileRatio(const metadata::FrameMetadataSnapshot& metadata) {
    if (!metadata.cameraContext) return 0.0f;
    float a = 0.0f, b = 0.0f;
    return raw_denoise::GreenNoiseToNormalized(metadata.sensorNoiseProfile.data(), metadata.sensorNoiseProfile.size(),
                                               metadata.cameraContext->rawPreviewCfa, 0.0f, 1.0f, a, b) && a > 0.0f && b >= 0.0f
               ? b / a
               : 0.0f;
}

}  // namespace rawrcam::develop::rendered
