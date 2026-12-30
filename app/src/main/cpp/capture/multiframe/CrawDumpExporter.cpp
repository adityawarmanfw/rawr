#include "capture/multiframe/CrawDumpExporter.h"

#include <android/log.h>
#include <sys/resource.h>

#include <algorithm>
#include <chrono>
#include <cmath>
#include <cstring>
#include <iomanip>
#include <rawr/raw_gpu_pipeline/ReplayMetadata.h>
#include <sstream>
#include <stdexcept>

#include "capture/persistence/CaptureJob.h"
#include "diagnostics/logging/RuntimeTraceRecorder.h"
#include "geometry/OrientationTransform.h"

namespace rawrcam::capture::multiframe {
namespace {
[[maybe_unused]] constexpr const char* kTag = "RawrCamNative";  // host log stubs drop it
// Low priority and few threads: the merge and the photo come first.
constexpr unsigned kEncodeThreads = 2;
constexpr int kNice = 10;
}  // namespace

CrawDumpTarget::CrawDumpTarget(encoding::craw::CrawDumpDestination destination, std::uint64_t requestId,
                               StringMailbox& box)
    : destination_(std::move(destination)), requestId_(requestId), box_(box) {}

CrawDumpTarget::~CrawDumpTarget() {
    if (!reported_) report(false, "craw_dump_abandoned");
}

void CrawDumpTarget::report(bool success, const std::string& error) {
    if (reported_) return;
    reported_ = true;
    destination_.fd.reset();  // the app publishes or deletes the file next
    box_.push(std::to_string(requestId_) + (success ? "\t1\t" : "\t0\t") + destination_.displayName + "\t" + error);
    diagnostics::RuntimeTraceRecorder::instance().record(success ? diagnostics::RuntimeTraceStage::ZslDumpComplete
                                                                 : diagnostics::RuntimeTraceStage::ZslDumpFail,
                                                         0, requestId_, -1, 0, 0, 1u);
    if (!success)
        __android_log_print(ANDROID_LOG_ERROR, kTag, "CRAW_DUMP_FAIL requestId=%llu %s",
                            static_cast<unsigned long long>(requestId_), error.c_str());
}

CrawDumpExporter::~CrawDumpExporter() {
    {
        std::lock_guard<std::mutex> lock(mutex_);
        stopped_ = true;
    }
    changed_.notify_one();
    if (thread_.joinable()) thread_.join();
}

void CrawDumpExporter::submit(std::unique_ptr<CrawDumpTarget> target, const std::string& journalPath,
                              std::vector<CrawDumpBracketFrame> bracket) noexcept {
    if (!target) return;
    try {
        auto journal = persistence::openJournal(journalPath);
        const auto& header = journal.header;
        if (!header.multiframe || header.metadata.empty() || header.referenceIndex >= header.metadata.size() ||
            !header.frame.metadata.cameraContext)
            throw std::runtime_error("craw_dump_journal_unusable");

        Request request;
        request.description.width = header.frame.width;
        request.description.height = header.frame.height;
        request.description.cfa = header.frame.metadata.cameraContext->rawPreviewCfa;
        request.description.quadMosaic = header.tuning.quadMerge != 0;
        request.description.referenceIndex = header.referenceIndex;
        request.description.quarterTurns = geometry::presentationQuarterTurns(
            header.frame.metadata.cameraContext->geometry.sensorOrientationDegrees,
            header.jpegRequested ? header.jpeg.output.deviceRotationDegrees : header.dng.deviceRotationDegrees);

        // Noise is fitted from the burst at merge time and offline replay re-fits it, so the replay record carries
        // the default model.
        std::ostringstream replay;
        replay << rawr::raw_gpu_pipeline::serializeReplayNoise(rawr::raw_merge_common::Config{})
               << "rawrReferenceIndex\t" << header.referenceIndex << '\n';
        // All or nothing, so that replay never mixes stored and recomputed rankings within one burst.
        const auto& scores = header.sharpnessScores;
        const bool scored = scores.size() == header.metadata.size() &&
                            std::all_of(scores.begin(), scores.end(), [](float s) { return std::isfinite(s); });
        for (std::size_t i = 0; i < header.metadata.size(); ++i) {
            encoding::craw::CrawDumpFrame frame;
            frame.frameId = i;
            frame.metadata = header.metadata[i];
            frame.extraTsv = replay.str();
            if (scored) {
                std::ostringstream line;
                line << std::setprecision(9) << "sharpnessScore\t" << scores[i] << '\n';
                frame.extraTsv += line.str();
            }
            frame.read = [read = journal.readFrame, i](std::vector<std::uint8_t>& out) { read(i, out); };
            request.frames.push_back(std::move(frame));
        }
        // Bracket frames follow the normal ones; they carry a non-zero optimizedStillRequestId.
        for (std::size_t i = 0; i < bracket.size(); ++i) {
            encoding::craw::CrawDumpFrame frame;
            frame.frameId = header.metadata.size() + i;
            frame.metadata = std::move(bracket[i].metadata);
            frame.extraTsv = replay.str();
            frame.read = [held = std::move(bracket[i].pixels)](std::vector<std::uint8_t>& out) { out = *held; };
            request.frames.push_back(std::move(frame));
        }
        {
            std::lock_guard<std::mutex> lock(mutex_);
            if (!thread_.joinable()) thread_ = std::thread([this] { run(); });
            request.target = std::move(target);
            queue_.push_back(std::move(request));
        }
        changed_.notify_one();
    } catch (const std::exception& e) {
        if (target) target->fail(e.what());
    }
}

void CrawDumpExporter::run() {
    setpriority(PRIO_PROCESS, 0, kNice);
    for (;;) {
        Request request;
        {
            std::unique_lock<std::mutex> lock(mutex_);
            changed_.wait(lock, [&] { return stopped_ || !queue_.empty(); });
            if (queue_.empty()) return;
            request = std::move(queue_.front());
            queue_.pop_front();
        }
        try {
            [[maybe_unused]] const auto begin = std::chrono::steady_clock::now();
            [[maybe_unused]] const auto bytes = encoding::craw::writeCrawDump(request.target->takeFd(), request.description,
                                                             request.frames, kEncodeThreads);
            __android_log_print(
                ANDROID_LOG_INFO, kTag, "CRAW_DUMP requestId=%llu frames=%zu bytes=%llu ms=%.1f",
                static_cast<unsigned long long>(request.target->requestId()), request.frames.size(),
                static_cast<unsigned long long>(bytes),
                std::chrono::duration<double, std::milli>(std::chrono::steady_clock::now() - begin).count());
            request.target->succeed();
        } catch (const std::exception& e) {
            request.target->fail(e.what());
        }
    }
}

}  // namespace rawrcam::capture::multiframe
