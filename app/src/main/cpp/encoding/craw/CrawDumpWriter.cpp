#include "encoding/craw/CrawDumpWriter.h"

#include <craw/Writer.h>
#include <sys/stat.h>
#include <unistd.h>

#include <algorithm>
#include <array>
#include <cerrno>
#include <cmath>
#include <cstdio>
#include <cstring>
#include <future>
#include <limits>
#include <numeric>
#include <sstream>
#include <stdexcept>

#include "encoding/craw/CrawFrameJson.h"
#include "encoding/craw/FrameMetadataTsv.h"
#include "geometry/CfaPattern.h"
#include "support/UniqueFd.h"

namespace rawrcam::encoding::craw {
namespace {

using rawrcam::metadata::FrameMetadataSnapshot;

constexpr const char* kCfaNames[] = {"RGGB", "GRBG", "GBRG", "BGGR"};

template <typename T, std::size_t N>
std::string jsonArray(const std::array<T, N>& values) {
    std::ostringstream out;
    out.precision(9);
    for (std::size_t i = 0; i < N; ++i) out << (i ? ',' : '[') << values[i];
    out << ']';
    return out.str();
}

void appendMatrix(std::ostringstream& out, const char* key, const rawrcam::metadata::Matrix3x3& matrix) {
    if (!matrix.valid) return;
    constexpr int kDenominator = 10000;
    out << ",\"" << key << "\":[";
    for (std::size_t i = 0; i < matrix.rowMajor.size(); ++i)
        out << (i ? "," : "") << '[' << std::lround(matrix.rowMajor[i] * kDenominator) << ',' << kDenominator << ']';
    out << ']';
}

// META (SPEC section 2): what a reader that knows nothing about this app needs to develop the frames.
std::string metaJson(const CrawDumpDescription& d, const FrameMetadataSnapshot& m, unsigned bitDepth) {
    std::ostringstream out;
    out.precision(17);
    out << "{\"generator\":\"RAWR\"";
    if (m.cameraContext)
        out << ",\"camera\":{\"camera_id\":" << jsonQuoted(m.cameraContext->cameraId) << '}';
    out << ",\"sensor\":{\"width\":" << d.width << ",\"height\":" << d.height << ",\"bit_depth\":" << bitDepth
        << ",\"cfa\":\"" << kCfaNames[std::min<std::uint32_t>(d.cfa, 3u)] << '"'
        << ",\"black_level\":" << jsonArray(rawrcam::geometry::reorderRggbByCode(m.blackLevelPhysicalRggb, d.cfa))
        << ",\"white_level\":" << m.effectiveWhiteLevel;
    // Camera2 orders the pairs by CFA cell, which is the spec's order too.
    if (m.sensorNoiseProfile.size() == 8u) {
        out << ",\"noise_profile\":[";
        for (std::size_t i = 0; i < 4u; ++i)
            out << (i ? "," : "") << '[' << m.sensorNoiseProfile[2 * i] << ',' << m.sensorNoiseProfile[2 * i + 1]
                << ']';
        out << ']';
    }
    if (m.cameraContext) {
        const auto& c = *m.cameraContext;
        const auto& area = c.geometry.activeArray;
        if (area.valid)
            out << ",\"active_array\":[" << area.left << ',' << area.top << ',' << area.right - area.left << ','
                << area.bottom - area.top << ']';
        appendMatrix(out, "color_matrix1", c.color.colorTransform1);
        appendMatrix(out, "color_matrix2", c.color.colorTransform2);
        appendMatrix(out, "forward_matrix1", c.color.forwardMatrix1);
        appendMatrix(out, "forward_matrix2", c.color.forwardMatrix2);
        appendMatrix(out, "calibration1", c.color.calibrationTransform1);
        appendMatrix(out, "calibration2", c.color.calibrationTransform2);
        if (c.color.referenceIlluminant1 >= 0) out << ",\"illuminant1\":" << c.color.referenceIlluminant1;
        if (c.color.referenceIlluminant2 >= 0) out << ",\"illuminant2\":" << c.color.referenceIlluminant2;
    }
    out << '}';
    if (d.quadMosaic) out << ",\"rawr_quad_mosaic\":true";
    out << '}';
    return out.str();
}

std::string frameJson(const CrawDumpFrame& frame, std::size_t bundleIndex, std::uint32_t cfa) {
    const auto& m = frame.metadata;
    std::ostringstream out;
    out << "{\"exposure_ns\":" << m.exposureTimeNs << ",\"iso\":" << m.sensitivity << ",\"dynamic_black_level\":"
        << jsonArray(rawrcam::geometry::reorderRggbByCode(m.blackLevelPhysicalRggb, cfa))
        << ",\"dynamic_white_level\":" << m.effectiveWhiteLevel << ",\"" << kBundleIndexKey << "\":" << bundleIndex
        << ",\"" << kMetadataTsvKey
        << "\":" << jsonQuoted(serializeFrameMetadataTsv(frame.frameId, m) + frame.extraTsv) << '}';
    return out.str();
}

void readFrame(const CrawDumpFrame& frame, std::size_t bytes, std::vector<std::uint8_t>& out) {
    frame.read(out);
    if (out.size() != bytes) throw std::runtime_error("craw_dump_frame_size");
}

unsigned sampleBits(const std::uint16_t* samples, std::size_t count) {
    // The OR of all samples is as wide as the largest one, and vectorises where std::max_element does not.
    std::uint16_t largest = 0;
    for (std::size_t i = 0; i < count; ++i) largest |= samples[i];
    unsigned bits = 1;
    while ((std::uint32_t{1} << bits) <= largest) ++bits;
    return bits;
}

}  // namespace

std::uint64_t writeCrawDump(OutputFd fd, const CrawDumpDescription& description,
                            const std::vector<CrawDumpFrame>& frames, unsigned threads) {
    if (!fd.valid() || frames.empty() || description.referenceIndex >= frames.size() || description.width == 0 ||
        description.height == 0 || (description.width & 1u) || (description.height & 1u))
        throw std::invalid_argument("craw_dump_request_invalid");
    const std::size_t pixels = std::size_t(description.width) * description.height;
    const std::size_t bytes = pixels * sizeof(std::uint16_t);

    // The container needs strictly increasing timestamps.
    std::vector<std::size_t> order(frames.size());
    std::iota(order.begin(), order.end(), std::size_t{0});
    std::stable_sort(order.begin(), order.end(), [&](std::size_t a, std::size_t b) {
        return frames[a].metadata.timestampNs < frames[b].metadata.timestampNs;
    });

    const auto& reference = frames[description.referenceIndex].metadata;
    const unsigned referenceBits =
        static_cast<unsigned>(std::log2(std::max(1.0, std::floor(double(reference.effectiveWhiteLevel))))) + 1u;
    const std::string meta = metaJson(description, reference, referenceBits);

    // Kept to report the size: the writer closes its own descriptor.
    const rawrcam::support::UniqueFd sizeFd(::dup(fd.get()));
    std::FILE* file = ::fdopen(fd.get(), "wb");
    if (!file) throw std::runtime_error(std::string("craw_dump_open_failed: ") + std::strerror(errno));
    (void)fd.release();

    std::vector<std::uint8_t> current, next, payload;
    readFrame(frames[order.front()], bytes, current);
    ::craw::FrameDesc desc{};
    desc.width = description.width;
    desc.height = description.height;
    desc.cfa = static_cast<::craw::Cfa>(std::min<std::uint32_t>(description.cfa, 3u));
    desc.codec = 3;          // CRAW Live, lossless
    desc.frameCrc = false;  // every container chunk carries its own CRC32C

    ::craw::Writer writer(file, meta);
    std::int64_t lastTimestamp = std::numeric_limits<std::int64_t>::min();
    for (std::size_t k = 0; k < order.size(); ++k) {
        // The next frame's read overlaps this frame's encode.
        std::future<void> prefetch;
        if (k + 1 < order.size())
            prefetch = std::async(std::launch::async, [&, k] { readFrame(frames[order[k + 1]], bytes, next); });
        const auto* samples = reinterpret_cast<const std::uint16_t*>(current.data());
        desc.bitDepth = static_cast<std::uint8_t>(sampleBits(samples, pixels));
        ::craw::encodeFrame(samples, description.width, desc, payload, threads);
        const auto& frame = frames[order[k]];
        lastTimestamp = std::max<std::int64_t>(static_cast<std::int64_t>(frame.metadata.timestampNs),
                                               k ? lastTimestamp + 1 : 0);
        writer.addEncodedFrame(payload.data(), payload.size(), lastTimestamp,
                               frameJson(frame, order[k], description.cfa));
        if (prefetch.valid()) {
            prefetch.get();
            current.swap(next);
        }
    }
    writer.close();
    struct stat info{};
    return sizeFd.valid() && ::fstat(sizeFd.get(), &info) == 0 ? static_cast<std::uint64_t>(info.st_size) : 0u;
}

}  // namespace rawrcam::encoding::craw
