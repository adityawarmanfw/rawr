#pragma once

#include <condition_variable>
#include <cstdint>
#include <deque>
#include <memory>
#include <mutex>
#include <string>
#include <thread>
#include <vector>

#include "capture/multiframe/SharedCompletionMailbox.h"
#include "encoding/craw/CrawDumpDestination.h"
#include "encoding/craw/CrawDumpWriter.h"
#include "metadata/FrameMetadataSnapshot.h"

namespace rawrcam::capture::multiframe {

// One burst's .craw destination. Reports exactly one completion on `box`
// ("requestId \t success \t name \t error"), also when it is dropped before the export ran; the app then publishes or
// deletes the file.
class CrawDumpTarget {
   public:
    CrawDumpTarget(encoding::craw::CrawDumpDestination destination, std::uint64_t requestId, StringMailbox& box);
    ~CrawDumpTarget();
    CrawDumpTarget(const CrawDumpTarget&) = delete;
    CrawDumpTarget& operator=(const CrawDumpTarget&) = delete;

    std::uint64_t requestId() const noexcept { return requestId_; }
    encoding::OutputFd takeFd() noexcept { return std::move(destination_.fd); }
    void succeed() { report(true, {}); }
    void fail(const std::string& error) { report(false, error); }

   private:
    void report(bool success, const std::string& error);
    encoding::craw::CrawDumpDestination destination_;
    std::uint64_t requestId_;
    StringMailbox& box_;
    bool reported_ = false;
};

// A post-shutter bracket frame: not in the journal, so it arrives as packed RAW16 in memory.
struct CrawDumpBracketFrame {
    rawrcam::metadata::FrameMetadataSnapshot metadata;
    std::shared_ptr<const std::vector<std::uint8_t>> pixels;
};

// Writes .craw dumps on its own low-priority thread, from the burst's recovery journal: it starts as soon as the
// journal is durable and does not depend on the merge or the photo outputs.
class CrawDumpExporter {
   public:
    CrawDumpExporter() = default;
    ~CrawDumpExporter();  // writes what is queued first
    CrawDumpExporter(const CrawDumpExporter&) = delete;
    CrawDumpExporter& operator=(const CrawDumpExporter&) = delete;

    // Call once the journal is durable and before anything can retire it: the journal is opened here. A null target
    // (no dump requested) does nothing; a failure is reported on the target.
    void submit(std::unique_ptr<CrawDumpTarget> target, const std::string& journalPath,
                std::vector<CrawDumpBracketFrame> bracket = {}) noexcept;

   private:
    struct Request {
        std::unique_ptr<CrawDumpTarget> target;
        encoding::craw::CrawDumpDescription description;
        std::vector<encoding::craw::CrawDumpFrame> frames;
    };
    void run();
    std::mutex mutex_;
    std::condition_variable changed_;
    std::deque<Request> queue_;
    bool stopped_ = false;
    std::thread thread_;
};

}  // namespace rawrcam::capture::multiframe
