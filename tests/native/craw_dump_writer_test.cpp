#include <craw/Decoder.h>
#include <craw/Reader.h>
#include <fcntl.h>
#include <unistd.h>

#include <cassert>
#include <cstring>
#include <filesystem>
#include <iostream>
#include <stdexcept>

#include "encoding/craw/CrawDumpWriter.h"
#include "encoding/craw/CrawFrameJson.h"
#include "encoding/craw/FrameMetadataTsv.h"

using namespace rawrcam::encoding::craw;
using rawrcam::encoding::OutputFd;

namespace {
constexpr std::uint32_t kWidth = 322;  // not a multiple of the codec's block sizes
constexpr std::uint32_t kHeight = 146;

std::vector<std::uint16_t> pattern(std::size_t frame, std::uint16_t largest) {
    std::vector<std::uint16_t> out(std::size_t(kWidth) * kHeight);
    std::uint32_t state = 0x12345u + static_cast<std::uint32_t>(frame);
    for (auto& v : out) {
        state = state * 1664525u + 1013904223u;
        v = static_cast<std::uint16_t>(64u + (state >> 20) % 800u);
    }
    out.back() = largest;
    return out;
}

int createFile(const std::string& path) {
    const int fd = ::open(path.c_str(), O_CREAT | O_TRUNC | O_WRONLY, 0600);
    assert(fd >= 0);
    return fd;
}
}  // namespace

int main() {
    const auto path = (std::filesystem::temp_directory_path() / "craw_dump_writer_test.craw").string();
    // Out of order and with a repeat: the container needs increasing timestamps, the bundle keeps its own order.
    const std::uint64_t timestamps[] = {3000, 1000, 1000, 2000};
    const std::uint16_t largest[] = {1023, 1000, 65535, 16383};

    std::vector<std::vector<std::uint16_t>> source;
    std::vector<CrawDumpFrame> frames;
    for (std::size_t i = 0; i < 4; ++i) {
        source.push_back(pattern(i, largest[i]));
        CrawDumpFrame frame;
        frame.frameId = 40 + i;
        frame.metadata.timestampNs = timestamps[i];
        frame.metadata.exposureTimeNs = 5'000'000;
        frame.metadata.sensitivity = 400;
        frame.metadata.effectiveWhiteLevel = 1023;
        frame.metadata.blackLevelPhysicalRggb = {60, 61, 62, 63};
        frame.metadata.lensShadingMap = {1.0f, 1.25f, 1.5f, 1.75f};
        frame.metadata.lensShadingMapWidth = frame.metadata.lensShadingMapHeight = 1;
        frame.metadata.colorCorrectionGainsRggb = {2.0f, 1.0f, 1.0f, 1.5f};
        frame.metadata.neutralColorPoint = {0.5f, 1.0f, 0.625f};
        frame.metadata.hasNeutralColorPoint = true;
        frame.extraTsv = "rawrReferenceIndex\t1\nquoted\t\"a\\b\"\n";
        frame.read = [&source, i](std::vector<std::uint8_t>& out) {
            out.resize(source[i].size() * 2);
            std::memcpy(out.data(), source[i].data(), out.size());
        };
        frames.push_back(std::move(frame));
    }
    CrawDumpDescription description;
    description.width = kWidth;
    description.height = kHeight;
    description.cfa = 1;  // GRBG
    description.quadMosaic = true;
    description.referenceIndex = 1;

    const auto bytes = writeCrawDump(OutputFd(createFile(path)), description, frames, 4);
    assert(bytes == std::filesystem::file_size(path));

    const craw::Reader reader(path);
    assert(!reader.recovered() && reader.frameCount() == 4);
    assert(reader.metaJson().find("\"cfa\":\"GRBG\"") != std::string::npos);
    assert(reader.metaJson().find("\"black_level\":[61,60,63,62]") != std::string::npos);
    assert(reader.metaJson().find("\"rawr_quad_mosaic\":true") != std::string::npos);
    assert(reader.metaJson().find("\"photon_burst_version\":1,\"video\":{\"rotation\":0}") != std::string::npos);
    assert(reader.metaJson().find("\"gain_map\":[1,1.25,1.5,1.75]") != std::string::npos);

    std::vector<bool> seen(4);
    std::int64_t previous = 0;
    std::vector<std::uint16_t> decoded;
    for (std::size_t i = 0; i < reader.frameCount(); ++i) {
        const auto record = reader.frame(i);
        assert(record.timestampNs > previous);
        previous = record.timestampNs;
        const auto key = std::string("\"") + std::string(kBundleIndexKey) + "\":";
        const auto at = record.metaJson.find(key);
        assert(at != std::string::npos);
        const std::size_t index = std::stoul(record.metaJson.substr(at + key.size()));
        assert(index < 4 && !seen[index]);
        seen[index] = true;
        const auto has = [&](const std::string& text) { return record.metaJson.find(text) != std::string::npos; };
        // Frame 1 is the reference, so it leads the merge order; GRBG keeps Camera2's green order.
        assert(has("\"photon_merge_index\":" + std::to_string(index == 1 ? 0 : index == 0 ? 1 : index) + ","));
        assert(has("\"awb_gains\":[2,1,1,1.5]") && has("\"asShotNeutral\":[0.5,1,0.625]"));
        assert(has("\"lshd_ref\":1,") && has("\"lensShadingMap\":[[1],[1.25],[1.5],[1.75]]"));
        assert(jsonStringMember(record.metaJson, kMetadataTsvKey) ==
               serializeFrameMetadataTsv(frames[index].frameId, frames[index].metadata) + frames[index].extraTsv);
        craw::decodeFrame(record.payload, record.payloadSize, decoded, 4);
        assert(decoded == source[index]);
    }

    // A frame that cannot be read fails the whole dump, and the descriptor is closed.
    frames[3].read = [](std::vector<std::uint8_t>&) { throw std::runtime_error("unreadable"); };
    const int fd = createFile(path);
    bool threw = false;
    try {
        writeCrawDump(OutputFd(fd), description, frames, 2);
    } catch (const std::runtime_error&) {
        threw = true;
    }
    assert(threw && ::fcntl(fd, F_GETFD) == -1);
    std::filesystem::remove(path);
    std::cout << "craw dump writer ok\n";
}
