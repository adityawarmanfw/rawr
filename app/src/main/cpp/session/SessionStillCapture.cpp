#include <algorithm>
#include <chrono>
#include <cmath>
#include <thread>

#include "capture/CaptureRequest.h"
#include "capture/BurstLimits.h"
#include "capture/multiframe/MergeExposure.h"
#include "capture/persistence/CaptureJob.h"
#include "develop/render/DenoiseProfile.h"
#include "local_tone/ExposureFusion.h"
// Still + multiframe capture routing.
#include "camera/NativeCameraController.h"
#include "diagnostics/logging/NativeLog.h"
#include "session/SessionEngine.h"

namespace rawrcam::session {
uint64_t SessionEngine::recoverStill(const std::string& name, bool multiframe, int dng, int merged, int jpeg) {
    std::lock_guard<std::mutex> lock(mu_);
    try {
        // recover() owns the descriptors from its first statement, including when it throws.
        if (vulkanContext_.device() != VK_NULL_HANDLE && (dng >= 0 || merged >= 0 || jpeg >= 0))
            return capture_.single().recover(name, multiframe, dng, merged, jpeg);
    } catch (const std::exception& e) {
        appendDiagnostic("STILL_RECOVERY_FAILED " + std::string(e.what()));
        return 0;
    }
    for (int fd : {dng, merged, jpeg})
        if (fd >= 0) close(fd);
    return 0;
}

namespace {
constexpr uint64_t kFullSizeUltraPixels = 100'000'000;  // 200 MP stills
}  // namespace

uint64_t SessionEngine::requestRawStillCapture(rawrcam::encoding::dng::DngCaptureContext dngContext,
                                               rawrcam::capture::JpegCaptureRequest jpegContext) {
    // Rejections close the destinations as the contexts go out of scope.
    if (!dngContext.outputFd.valid() && !jpegContext.output.outputFd.valid()) {
        appendDiagnostic("RAW_STILL_CAPTURE_REQUEST_REJECTED reason=invalid_dng_fd");
        return 0;
    }
    const bool jpegRequested = jpegContext.output.outputFd.valid();
    if (jpegRequested && (jpegContext.output.quality < 95 || jpegContext.output.quality > 100)) {
        appendDiagnostic("RAW_STILL_CAPTURE_REQUEST_REJECTED reason=invalid_jpeg_quality quality=" +
                         std::to_string(jpegContext.output.quality));
        return 0;
    }
    auto* camera = cameraControls_.controller();
    if (!camera || !camera->stillCaptureMetadataReady()) {
        appendDiagnostic("RAW_STILL_CAPTURE_REQUEST_REJECTED reason=camera_not_streaming");
        return 0;
    }
    const bool fullSize = camera->hasFullSizeCapture();
    // Flash: its own fresh frame (precapture + still, or M's single flash); it covers a long M shutter too.
    const bool flash = !fullSize && camera->flashStillArmed();
    const auto longExposure = fullSize || flash ? std::nullopt : camera->deferredCaptureExposure();
    // A press while earlier stills still hold the capture budget (a 200 MP
    // frame is 382 MiB until saved) waits for it instead of being refused.
    // Presses run on the capture queue; the session lock isn't held.
    uint64_t snapshotBytes = 0;
    {
        std::lock_guard<std::mutex> lock(mu_);
        snapshotBytes = capture_.single().rawSnapshotBytes();
    }
    if (snapshotBytes && !rawrcam::capture::persistence::canReserve(filesDir_, snapshotBytes, true)) {
        const auto start = std::chrono::steady_clock::now();
        const auto deadline = start + std::chrono::seconds(5);
        bool admitted = false;
        while (!admitted && std::chrono::steady_clock::now() < deadline) {
            std::this_thread::sleep_for(std::chrono::milliseconds(50));
            admitted = rawrcam::capture::persistence::canReserve(filesDir_, snapshotBytes, true);
        }
        appendDiagnostic("RAW_STILL_CAPTURE_BUDGET_WAIT admitted=" + std::to_string(admitted ? 1 : 0) + " waitedMs=" +
                         std::to_string(std::chrono::duration_cast<std::chrono::milliseconds>(
                                            std::chrono::steady_clock::now() - start)
                                            .count()));
    }
    std::unique_lock<std::mutex> lock(mu_);
    dngContext.autoKeyEv = appliedAutoKeyEv();
    if (dngContext.captureTone) {
        auto capturedTone = std::make_shared<tonemap::TonemapParams>(*dngContext.captureTone);
        // The frame is picked later; noise-limit by the latest viewfinder frame.
        applyAutoKey(*capturedTone, latestLiftNoise(capturedTone->aePostGain * std::exp2(capturedTone->exposureEV)));
        dngContext.captureTone = std::move(capturedTone);
    }
    // Long exposure: the viewfinder runs a shorter shutter, so the capture is
    // its own one-shot frame; wait for it instead of the next viewfinder frame.
    // Flash: precapture (up to 1.5 s) + the still; an M flash at a long shutter adds
    // its exposure.
    const auto flashWait = std::chrono::milliseconds(
        4500 + (flash ? camera->controlState().requestedExposureTimeNs / 1'000'000 : 0));
    // Armed before the request exists, so no viewfinder frame can slip in between (otherwise the photo
    // would be the first viewfinder frame after the press instead of the flash / long exposure frame).
    if (flash) capture_.single().expectOptimizedFrameForNextRequest(flashWait);
    if (longExposure)
        capture_.single().expectOptimizedFrameForNextRequest(
            std::chrono::milliseconds(longExposure->exposureTimeNs / 1'000'000 + 1000));
    const uint64_t requestId = capture_.requestSingle(std::move(dngContext), std::move(jpegContext), [this] {
        return ingressQueue_.latestTimestamp(realtime_.generation());
    });
    if (requestId != 0 && fullSize) {
        // Capture-stream lens: the photo is the full-size still this request asks for.
        // The sensor switch takes ~0.4 s at 50 MP; a 200 MP still takes ~1 s
        // on the telephoto and ~4.5 s on the main camera.
        auto wait = std::chrono::milliseconds(1500);
        {
            std::lock_guard<std::mutex> stillLock(fullSize_.mutex);
            fullSize_.requestIds.insert(requestId);
            if (fullSize_.context && uint64_t(fullSize_.context->geometry.rawBufferWidth) *
                                             fullSize_.context->geometry.rawBufferHeight >
                                         kFullSizeUltraPixels)
                wait = std::chrono::milliseconds(8000);
        }
        if (const auto exposure = camera->deferredCaptureExposure())
            wait += std::chrono::milliseconds(exposure->exposureTimeNs / 1'000'000);
        capture_.single().expectOptimizedFrame(requestId, wait);
        // Focus preparation consumes callback results; never wait under mu_.
        lock.unlock();
        const bool sent = camera->captureFullSize(requestId, 1);
        lock.lock();
        if (!sent) {
            capture_.single().failAcquisition(requestId, "full_size_preparation_failed");
            std::lock_guard<std::mutex> stillLock(fullSize_.mutex);
            fullSize_.requestIds.erase(requestId);
            appendDiagnostic("FULL_SIZE_SUBMIT_FAILED requestId=" + std::to_string(requestId));
        }
    }
    if (requestId != 0 && flash) {
        capture_.single().expectOptimizedFrame(requestId, flashWait);
        // The precapture wait reads callback results; never under mu_.
        lock.unlock();
        const bool sent = camera->captureFlash(requestId);
        lock.lock();
        if (!sent) {
            capture_.single().expectOptimizedFrame(requestId);
            appendDiagnostic("RAW_STILL_FLASH_SUBMIT_FAILED requestId=" + std::to_string(requestId));
        }
    }
    if (requestId != 0 && longExposure) {
        const auto waitMs = std::chrono::milliseconds(longExposure->exposureTimeNs / 1'000'000 + 1000);
        capture_.single().expectOptimizedFrame(requestId, waitMs);
        if (!camera->captureLongExposure(requestId, nullptr)) {
            // Nothing submitted: fall back to the viewfinder frame promptly.
            capture_.single().expectOptimizedFrame(requestId);
            appendDiagnostic("RAW_STILL_LONG_EXPOSURE_SUBMIT_FAILED requestId=" + std::to_string(requestId));
        }
    }
    finalizeDeferredSurfaceDetach();
    return requestId;
}

bool SessionEngine::stillCaptureHoldsCamera() {
    std::lock_guard<std::mutex> lock(mu_);
    return capture_.holdsCameraFrames();
}

std::string SessionEngine::pollDngWriteCompletion() {
    std::lock_guard<std::mutex> lock(mu_);
    return capture_.pollDng();
}

std::string SessionEngine::pollJpegWriteCompletion() {
    std::lock_guard<std::mutex> lock(mu_);
    const auto result = capture_.pollJpeg();
    finalizeDeferredSurfaceDetach();
    return result;
}

void SessionEngine::setPersistZslRingEnabled(bool enabled) {
    std::lock_guard<std::mutex> lock(mu_);
    capture_.multiframe().setPersistZslRingEnabled(enabled);
    LOGI("ZSL_RING enabled=%s", enabled ? "true" : "false");
}
void SessionEngine::setExperimentalMultiframeEnabled(bool enabled) {
    std::lock_guard<std::mutex> lock(mu_);
    multiframeWanted_ = enabled;
    if (enabled || !multiframePressInFlight_) applyMultiframeSwitchLocked();
}
void SessionEngine::applyMultiframeSwitchLocked() {
    if (capture_.multiframe().experimentalMultiframeEnabled() == multiframeWanted_) return;
    capture_.multiframe().setExperimentalMultiframeEnabled(multiframeWanted_);
    // Fill the bridge the ring copies from, so the toggle needs no camera
    // restart. Turning off keeps it until the next reconfigure drops it.
    if (multiframeWanted_) realtime_.ensureMultiframeBridge();
    LOGI("MULTIFRAME_EXPERIMENTAL enabled=%s", multiframeWanted_ ? "true" : "false");
}
rawr::local_tone::LiftNoise SessionEngine::liftNoiseFor(const metadata::FrameMetadataSnapshot& m, float renderGain,
                                                        std::uint32_t frames) noexcept {
    rawr::local_tone::LiftNoise n{};
    n.renderGain = renderGain;
    n.frames = std::max<std::uint32_t>(1u, frames);
    float shot = 0.0f, read = 0.0f;
    if (develop::rendered::resolveDenoiseNoise(m, shot, read)) {
        n.shot = shot;
        n.read = read;
    }
    return n;
}
void SessionEngine::setLocalTone(float shadowsEv, float highlightsEv, float sigma, unsigned coarsestMip, bool boostLocalContrast) {
    const float ev = std::isfinite(shadowsEv) && shadowsEv > 0.0f
                         ? std::clamp(shadowsEv, rawr::local_tone::kMinShadowsEv, rawr::local_tone::kMaxShadowsEv)
                         : 0.0f;
    localToneHighlightsEv_.store(std::isfinite(highlightsEv) ? std::clamp(highlightsEv, 0.5f, 2.0f) : 2.0f, std::memory_order_relaxed);
    localToneSigma_.store(std::isfinite(sigma) ? std::clamp(sigma, 3.0f, 5.0f) : 5.0f, std::memory_order_relaxed);
    localToneMip_.store(std::clamp(coarsestMip, 6u, 8u), std::memory_order_relaxed);
    localToneBoost_.store(boostLocalContrast, std::memory_order_relaxed);
    localToneShadowsEv_.store(ev, std::memory_order_relaxed);
    LOGI("LOCAL_TONE shadowsEv=%.2f", ev);
}
void SessionEngine::setPersistentEngineEnabled(bool enabled) {
    std::lock_guard<std::mutex> lock(mu_);
    capture_.multiframe().setPersistentEngineEnabled(enabled);
    LOGI("PERSISTENT_ENGINE enabled=%s", enabled ? "true" : "false");
}
uint32_t SessionEngine::preparedBracketFrameCount() {
    std::lock_guard<std::mutex> lock(mu_);
    return capture_.multiframe().preparedBracketFrameCount();
}
void SessionEngine::setRextureBracketEnabled(bool enabled) {
    std::lock_guard<std::mutex> lock(mu_);
    capture_.multiframe().setRextureBracketEnabled(enabled);
}
uint32_t SessionEngine::prepareExperimentalMultiframe(uint32_t maxFrames, bool bracket, bool quadMerge) {
    {
        std::lock_guard<std::mutex> lock(mu_);
        multiframePressInFlight_ = true;
    }
    const auto frames = collectMultiframeBurst(maxFrames, bracket, quadMerge);
    // Fewer than two frames is no merge: nothing further is started or cancelled. Otherwise the press ends in
    // startPreparedMultiframeCapture or cancelPreparedMultiframeCapture.
    if (frames < 2u) {
        std::lock_guard<std::mutex> lock(mu_);
        multiframePressInFlight_ = false;
        applyMultiframeSwitchLocked();
    }
    return frames;
}
uint32_t SessionEngine::collectMultiframeBurst(uint32_t maxFrames, bool bracket, bool quadMerge) {
    // Long exposure (shutter past the viewfinder cap): the ZSL ring holds only
    // viewfinder frames, so the merge takes a burst
    // of post-shutter frames at that shutter (full-size stills below on a
    // capture-stream lens).
    if (const auto* controller = cameraControls_.controller()) {
        if (const auto exposure = controller->deferredCaptureExposure()) {
            if (!controller->hasFullSizeCapture())
                return prepareLongExposureBurst(maxFrames, exposure->exposureTimeNs);
        }
    }
    // Flash Auto / On: the ring's frames are unlit, so the merge takes a burst of flash-lit frames instead.
    if (const auto* controller = cameraControls_.controller();
        controller && !controller->hasFullSizeCapture() && controller->flashStillArmed())
        return prepareFlashBurst(maxFrames);
    // Capture-stream lens: the ZSL ring holds only binned viewfinder frames;
    // the merge takes a burst of full-size stills requested now.
    if (const auto* controller = cameraControls_.controller(); controller && controller->hasFullSizeCapture()) {
        const uint32_t profileLimit = controller->fullSizeBurstLimit();
        const uint32_t cap = capture::fullSizeBurstCount(maxFrames, profileLimit);
        LOGI("MULTIFRAME_FULL_SIZE_PLAN requested=%u profileLimit=%u effective=%u sequential=%d",
             maxFrames, profileLimit, cap, controller->fullSizeBurstSequential() ? 1 : 0);
        // A lens whose HAL fails full-size bursts takes a single still instead.
        if (cap < 2u) {
            LOGI("MULTIFRAME_FULL_SIZE_SINGLE limit=%u", cap);
            return 0u;
        }
        return prepareFullSizeBurst(cap, quadMerge);
    }
    const uint32_t limit = std::min<uint32_t>(maxFrames, capture::kMaxBurstFrames);
    auto* controller = cameraControls_.controller();
    if (controller && bracket) {
        if (pipelineCallbacks_.rawrAeEngaged()) return prepareLadderCapture(limit);
        LOGW("LADDER_SKIP reason=rawr_ae_off");
    }
    std::lock_guard<std::mutex> lock(mu_);
    return capture_.multiframe().prepareExperimentalMultiframeOnShutter(limit);
}
// Requests the ladder's frames (LadderPlan.h) with rawr AE held, and freezes the normal burst once they start to
// arrive: the requests queue behind the frames already in flight, and the last of those is the reference, one frame
// before the ladder. The ladder rides along with the normal burst and is merged with it (LadderMerge.h).
uint32_t SessionEngine::prepareLadderCapture(uint32_t limit) {
    using namespace std::chrono_literals;
    auto* controller = cameraControls_.controller();
    if (!controller) return 0u;
    // AE well off its target: let it arrive first. Smaller errors shoot at once.
    constexpr double kShootNowEv = 1.0;
    const double pendingEv = pipelineCallbacks_.rawrAePendingEv();
    const bool waited = std::abs(pendingEv) > kShootNowEv;
    const auto pressed = std::chrono::steady_clock::now();
    while (waited && !pipelineCallbacks_.rawrAeSettled() && std::chrono::steady_clock::now() - pressed < 500ms)
        std::this_thread::sleep_for(20ms);
    struct Hold {
        SessionFrameCallbacks& callbacks;
        ~Hold() { callbacks.setRawrAeHold(false); }
    } hold{pipelineCallbacks_};
    pipelineCallbacks_.setRawrAeHold(true);
    // The last request needs a few frames to reach the ring.
    if (waited) std::this_thread::sleep_for(150ms);
    LOGI("LADDER_PRESS aePendingEv=%.2f waited=%d settled=%d waitMs=%.0f", pendingEv, waited ? 1 : 0,
         pipelineCallbacks_.rawrAeSettled() ? 1 : 0,
         std::chrono::duration<double, std::milli>(std::chrono::steady_clock::now() - pressed).count());

    std::unique_lock<std::mutex> lock(mu_);
    auto& multiframe = capture_.multiframe();
    const auto base = multiframe.newestRingMetadata();
    const auto freeSlots = multiframe.ladderFreeSlots(limit);
    std::vector<capture::multiframe::LadderFrame> plan;
    if (base) {
        lock.unlock();
        plan = controller->planLadderFrames(*base, freeSlots);
        lock.lock();
    }
    const auto collector = multiframe.armLadderFrames(static_cast<std::uint32_t>(plan.size()));
    if (!collector)
        LOGW("LADDER_SKIP reason=%s freeSlots=%u",
             freeSlots == 0u || !plan.empty() ? "ring" : "no_plan", freeSlots);
    const auto requestId = collector ? collector->requestId() : 0u;
    std::uint64_t firstLadderNs = 0;
    std::chrono::steady_clock::time_point submitted{};
    bool sent = false;
    if (collector) {
        lock.unlock();
        try {
            sent = controller->captureLadderFrames(requestId, plan);
            submitted = std::chrono::steady_clock::now();
            // A few frames in, so the normal frames ahead of them have all retired into the ring.
            if (sent) firstLadderNs = collector->waitForArrivals(3u, submitted + 2000ms);
        } catch (const std::exception& e) {
            LOGW("LADDER_ACQUIRE_FAIL %s", e.what());
        }
        lock.lock();
    }
    std::uint32_t normalCount = multiframe.prepareExperimentalMultiframeOnShutter(limit, firstLadderNs);
    if (waited && normalCount >= 2u) normalCount = multiframe.dropPreparedOffExposure(0.25);
    if (!collector) return normalCount;
    const auto normalTimes = multiframe.preparedTimestampsNs();
    lock.unlock();
    std::vector<capture::multiframe::FrozenBurst> frames;
    try {
        if (sent && normalCount >= 2u) frames = collector->takeUntilIdle(submitted + 3000ms, 500ms);
    } catch (const std::exception& e) {
        LOGW("LADDER_ACQUIRE_FAIL %s", e.what());
    }
    controller->endLadderCapture();
    // Timing against the reference (the newest normal frame): did the queued frames arrive, and how far is the ladder?
    const std::uint64_t referenceNs = normalTimes.empty() ? 0u : normalTimes.back();
    const auto sinceReferenceMs = [&](std::uint64_t timestampNs) {
        return (double(timestampNs) - double(referenceNs)) * 1.0e-6;
    };
    if (referenceNs != 0u && base) {
        std::string gaps;
        for (std::size_t i = normalTimes.size() > 10u ? normalTimes.size() - 10u : 1u; i < normalTimes.size(); ++i) {
            char text[16];
            std::snprintf(text, sizeof(text), " %.0f", double(normalTimes[i] - normalTimes[i - 1u]) * 1.0e-6);
            gaps += text;
        }
        LOGI("LADDER_TIMING referenceAfterPressFrameMs=%.1f firstLadderMs=%.1f lastNormalGapsMs=%s",
             -sinceReferenceMs(base->timestampNs), firstLadderNs ? sinceReferenceMs(firstLadderNs) : std::nan(""),
             gaps.c_str());
    }
    // What each delivered frame reports against what was asked, in the request's ISO. A mismatch stays in the dump.
    const double perRequest = controller->rawrAeContext().reportedPerRequest;
    for (std::size_t i = 0; i < frames.size(); ++i) {
        if (frames[i].metadata.empty()) continue;
        const auto& m = frames[i].metadata.front();
        const double iso = double(m.sensitivity) / (perRequest > 0.0 ? perRequest : 1.0);
        const auto wantedNs = m.requestedExposureTimeNs.value_or(0);
        const auto wantedIso = m.requestedSensitivity.value_or(0);
        const double errorEv = wantedNs > 0 && wantedIso > 0 && m.exposureTimeNs > 0 && iso > 0.0
                                   ? std::log2(double(m.exposureTimeNs) * iso / (double(wantedNs) * double(wantedIso)))
                                   : std::nan("");
        LOGI("LADDER_FRAME i=%zu atMs=%.1f requestedNs=%lld requestedIso=%d reportedNs=%lld reportedIso=%.0f "
             "errorEv=%.2f match=%d",
             i, frames[i].refs.empty() ? std::nan("") : sinceReferenceMs(frames[i].refs.front().timestampNs),
             static_cast<long long>(wantedNs), wantedIso, static_cast<long long>(m.exposureTimeNs), iso, errorEv,
             std::abs(errorEv) <= 0.1 ? 1 : 0);
    }
    const double captureMs =
        std::chrono::duration<double, std::milli>(std::chrono::steady_clock::now() - pressed).count();
    lock.lock();
    multiframe.abandonBracket(requestId);
    const auto received = frames.size();
    const auto attached = multiframe.attachLadderFrames(std::move(frames), plan, captureMs);
    LOGI("LADDER_RESULT request=%llu normal=%u planned=%zu received=%zu attached=%u",
         static_cast<unsigned long long>(requestId), normalCount, plan.size(), received, attached);
    return multiframe.preparedFrameCount();
}
uint32_t SessionEngine::prepareLongExposureBurst(uint32_t maxFrames, int64_t exposureTimeNs) {
    auto* controller = cameraControls_.controller();
    if (!controller) return 0u;
    std::shared_ptr<rawrcam::capture::multiframe::BracketCollector> collector;
    {
        std::lock_guard<std::mutex> lock(mu_);
        collector = capture_.multiframe().armLongExposureBurst(std::min<uint32_t>(maxFrames, capture::kMaxBurstFrames));
    }
    if (!collector) return 0u;
    const auto requestId = collector->requestId();
    const auto abandon = [&] {
        std::lock_guard<std::mutex> lock(mu_);
        capture_.multiframe().abandonBracket(requestId);
    };
    if (!controller->captureLongExposure(requestId, nullptr, collector->expected())) {
        abandon();
        LOGW("MULTIFRAME_LONG_BURST_SUBMIT_FAIL request=%llu", static_cast<unsigned long long>(requestId));
        return 0u;
    }
    // The frames queue behind the preview requests in flight: allow each its
    // exposure plus a second.
    const auto deadline = std::chrono::steady_clock::now() +
                          std::chrono::milliseconds(int64_t(collector->expected()) * (exposureTimeNs / 1'000'000 + 1000));
    return adoptCollectedBurst(collector, deadline, "MULTIFRAME_LONG_BURST_FRAMES");
}
// Flash with the merge: a burst of lit frames (the camera keeps the flash on across them) instead of the ring's
// unlit frames. 0 means no usable burst, and the press falls back to a single flash still.
uint32_t SessionEngine::prepareFlashBurst(uint32_t maxFrames) {
    auto* controller = cameraControls_.controller();
    if (!controller) return 0u;
    std::shared_ptr<rawrcam::capture::multiframe::BracketCollector> collector;
    {
        std::lock_guard<std::mutex> lock(mu_);
        collector = capture_.multiframe().armLongExposureBurst(
            std::min<uint32_t>(maxFrames, capture::kMaxBurstFrames));  // the ring's free slots cap it further
    }
    if (!collector) return 0u;
    const auto requestId = collector->requestId();
    const auto abandon = [&] {
        std::lock_guard<std::mutex> lock(mu_);
        capture_.multiframe().abandonBracket(requestId);
    };
    // Runs the precapture (pre-flash) and waits for AE before it submits the burst.
    if (!controller->captureFlash(requestId, collector->expected())) {
        abandon();
        LOGW("MULTIFRAME_FLASH_BURST_SUBMIT_FAIL request=%llu", static_cast<unsigned long long>(requestId));
        return 0u;
    }
    const auto deadline = std::chrono::steady_clock::now() +
                          std::chrono::milliseconds(3000 + int64_t(collector->expected()) * 250);
    // A frame the app drops (a stalled buffer) must not hold the shot for the whole deadline.
    return adoptCollectedBurst(collector, deadline, "MULTIFRAME_FLASH_BURST_FRAMES", std::chrono::milliseconds(600));
}
uint32_t SessionEngine::adoptCollectedBurst(
    const std::shared_ptr<rawrcam::capture::multiframe::BracketCollector>& collector,
    std::chrono::steady_clock::time_point deadline, const char* label, std::chrono::milliseconds idle) {
    const auto requestId = collector->requestId();
    auto taken = idle.count() > 0 ? collector->takeUntilIdle(deadline, idle) : collector->take(deadline);
    {
        std::lock_guard<std::mutex> lock(mu_);
        capture_.multiframe().abandonBracket(requestId);
    }
    rawrcam::capture::multiframe::FrozenBurst burst;
    for (auto& f : taken) {
        if (f.frames.size() != 1u || f.refs.size() != 1u || f.metadata.size() != 1u || f.colors.size() != 1u ||
            !f.snapshot)
            continue;
        if (!burst.snapshot)
            burst.snapshot = std::move(f.snapshot);
        else
            burst.extraSnapshots.push_back(std::move(f.snapshot));
        burst.refs.push_back(f.refs.front());
        burst.frames.push_back(f.frames.front());
        burst.metadata.push_back(std::move(f.metadata.front()));
        burst.colors.push_back(std::move(f.colors.front()));
    }
    LOGI("%s request=%llu expected=%u received=%zu", label, static_cast<unsigned long long>(requestId),
         collector->expected(), burst.frames.size());
    // Fewer than two frames is no merge: the press falls back to a single still.
    if (burst.frames.size() < 2u) return 0u;
    burst.referenceIndex = static_cast<std::uint32_t>(burst.frames.size() / 2u);
    burst.referenceMetadata = burst.metadata[burst.referenceIndex];
    burst.referenceColor = burst.colors[burst.referenceIndex];
    const auto prepared = static_cast<uint32_t>(burst.frames.size());
    std::lock_guard<std::mutex> lock(mu_);
    return capture_.multiframe().adoptPreparedCapture(
               std::make_unique<rawrcam::capture::multiframe::PendingMultiframeCapture>(std::move(burst)))
               ? prepared
               : 0u;
}
uint64_t SessionEngine::startPreparedMultiframeCapture(
    rawrcam::encoding::dng::DngCaptureContext baseDng, rawrcam::encoding::dng::DngCaptureContext mergedDng,
    rawrcam::capture::JpegCaptureRequest mergedJpeg, rawrcam::encoding::craw::CrawDumpDestination crawDump,
    rawrcam::capture::multiframe::MultiframeTuning tuning,
    rawrcam::capture::multiframe::MultiframeBaseFrameMode baseFrameMode) {
    uint64_t requestId = 0;
    {
        std::lock_guard<std::mutex> lock(mu_);
        // Noise limit for the merge: the reference frame's noise model at
        // its render gain over the frames merged.
        auto tone = look_.toneParams();
        rawr::local_tone::LiftNoise noise{};
        if (const auto reference = capture_.multiframe().preparedReferenceMetadata()) {
            const std::uint32_t frames = capture_.multiframe().preparedFrameCount();
            noise = liftNoiseFor(*reference, pipelineCallbacks_.postGainFor(*reference) * std::exp2(tone.exposureEV),
                                 frames);
        }
        applyAutoKey(tone, noise);
        if (baseDng.captureTone) {
            auto capturedTone = std::make_shared<tonemap::TonemapParams>(*baseDng.captureTone);
            applyAutoKey(*capturedTone, noise);
            baseDng.captureTone = std::move(capturedTone);
        }
        if (mergedDng.captureTone) {
            auto capturedTone = std::make_shared<tonemap::TonemapParams>(*mergedDng.captureTone);
            applyAutoKey(*capturedTone, noise);
            mergedDng.captureTone = std::move(capturedTone);
        }
        baseDng.autoKeyEv = tone.adaptiveTone.liftEv;
        mergedDng.autoKeyEv = baseDng.autoKeyEv;
        requestId = capture_.multiframe().startPreparedMultiframeCapture(
            std::move(baseDng), std::move(mergedDng), std::move(mergedJpeg), std::move(crawDump), tuning, baseFrameMode,
            tone, look_.requestedFilmEnabled(), look_.filmLook());
        multiframePressInFlight_ = false;
        applyMultiframeSwitchLocked();
    }
    return requestId;
}
void SessionEngine::cancelPreparedMultiframeCapture() {
    std::lock_guard<std::mutex> lock(mu_);
    capture_.multiframe().cancelPreparedMultiframeCapture();
    multiframePressInFlight_ = false;
    applyMultiframeSwitchLocked();
}

}  // namespace rawrcam::session
