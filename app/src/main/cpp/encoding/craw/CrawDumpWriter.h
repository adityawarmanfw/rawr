#pragma once

#include <cstddef>
#include <cstdint>
#include <functional>
#include <string>
#include <vector>

#include "encoding/OutputFd.h"
#include "metadata/FrameMetadataSnapshot.h"

namespace rawrcam::encoding::craw {

struct CrawDumpFrame {
    std::uint64_t frameId = 0;
    rawrcam::metadata::FrameMetadataSnapshot metadata;
    std::string extraTsv;  // appended to the metadata TSV: replay keys, sharpness score
    // Fills the frame's packed RAW16 (width * height * 2 bytes).
    std::function<void(std::vector<std::uint8_t>&)> read;
};

struct CrawDumpDescription {
    std::uint32_t width = 0;
    std::uint32_t height = 0;
    std::uint32_t cfa = 0;  // Camera2 arrangement code: RGGB 0, GRBG 1, GBRG 2, BGGR 3
    bool quadMosaic = false;
    std::uint32_t quarterTurns = 0;  // clockwise turns that stand the frames upright, as for the photo
    std::size_t referenceIndex = 0;  // frame whose metadata describes the take
};

// Writes the burst as one .craw file (lossless, CRAW Live) and returns its size. Takes ownership of `fd`.
// Frames are stored in timestamp order; each keeps its index in `frames`, which is the order replay restores.
// Throws std::runtime_error; the caller then discards the partial file.
std::uint64_t writeCrawDump(OutputFd fd, const CrawDumpDescription& description,
                            const std::vector<CrawDumpFrame>& frames, unsigned threads);

}  // namespace rawrcam::encoding::craw
