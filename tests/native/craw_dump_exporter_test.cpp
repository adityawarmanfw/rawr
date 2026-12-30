#include <craw/Decoder.h>
#include <craw/Reader.h>

#include <cassert>
#include <cstring>
#include <fcntl.h>
#include <filesystem>
#include <iostream>
#include <unistd.h>

#include "capture/multiframe/CrawDumpExporter.h"
#include "capture/persistence/CaptureJob.h"
#include "encoding/craw/CrawFrameJson.h"

using namespace rawrcam::capture::multiframe;
using namespace rawrcam::capture::persistence;
namespace dump = rawrcam::encoding::craw;

namespace {
constexpr std::uint32_t kWidth = 64, kHeight = 48;
constexpr std::size_t kBytes = kWidth * kHeight * 2u;

std::vector<std::uint8_t> frameBytes(std::size_t frame) {
    std::vector<std::uint8_t> out(kBytes);
    auto* samples = reinterpret_cast<std::uint16_t*>(out.data());
    for (std::size_t i = 0; i < kBytes / 2u; ++i) samples[i] = std::uint16_t((i * 37u + frame * 101u) % 1024u);
    return out;
}

std::unique_ptr<CrawDumpTarget> target(const std::string& path, std::uint64_t request, StringMailbox& box) {
    dump::CrawDumpDestination destination;
    destination.fd = rawrcam::encoding::OutputFd(::open(path.c_str(), O_CREAT | O_TRUNC | O_WRONLY, 0600));
    assert(destination.fd.valid());
    destination.displayName = "burst.craw";
    return std::make_unique<CrawDumpTarget>(std::move(destination), request, box);
}
}  // namespace

int main() {
    std::string directory = (std::filesystem::temp_directory_path() / "rawr-craw-dump-XXXXXX").string();
    assert(mkdtemp(directory.data()));
    const std::string journal = directory + "/burst.job", output = directory + "/burst.craw";

    CaptureJob job;
    job.multiframe = true;
    job.frame.width = kWidth;
    job.frame.height = kHeight;
    job.frame.packedRowStrideBytes = kWidth * 2u;
    auto camera = std::make_shared<rawrcam::metadata::CameraContextMetadata>();
    camera->cameraId = "2";
    camera->rawPreviewCfa = 3;  // BGGR
    camera->camera2Cfa = 3;
    job.frame.metadata.cameraContext = camera;
    job.referenceIndex = 1;
    for (std::size_t i = 0; i < 3; ++i) {
        rawrcam::metadata::FrameMetadataSnapshot m;
        m.cameraContext = camera;
        m.timestampNs = 1000 + i;
        m.effectiveWhiteLevel = 1023;
        job.metadata.push_back(m);
        job.parameters.emplace_back();
    }
    save(journal, job, std::function<void(size_t, std::vector<uint8_t>&)>(
                           [](size_t i, std::vector<uint8_t>& pixels) { pixels = frameBytes(i); }));

    StringMailbox box;
    {
        CrawDumpExporter exporter;
        std::vector<CrawDumpBracketFrame> bracket(1);
        bracket[0].metadata = job.metadata[0];
        bracket[0].metadata.timestampNs = 2000;
        bracket[0].metadata.optimizedStillRequestId = 9;
        bracket[0].pixels = std::make_shared<const std::vector<std::uint8_t>>(frameBytes(3));
        exporter.submit(target(output, 7, box), journal, std::move(bracket));
        // Publishing the photo retires the journal; the dump already holds it open.
        std::filesystem::remove(journal);
    }  // drains
    assert(box.poll() == "7\t1\tburst.craw\t");
    assert(box.empty());

    const craw::Reader reader(output);
    assert(reader.frameCount() == 4);
    assert(reader.metaJson().find("\"cfa\":\"BGGR\"") != std::string::npos);
    std::vector<std::uint16_t> decoded;
    for (std::size_t i = 0; i < 4; ++i) {
        const auto record = reader.frame(i);
        craw::decodeFrame(record.payload, record.payloadSize, decoded);
        const auto expected = frameBytes(i);
        assert(decoded.size() * 2u == expected.size() &&
               std::memcmp(decoded.data(), expected.data(), expected.size()) == 0);
        const auto tsv = dump::jsonStringMember(record.metaJson, dump::kMetadataTsvKey);
        assert(tsv.find("rawrReferenceIndex\t1\n") != std::string::npos);
        assert((tsv.find("optimizedStillRequestId\t9\n") != std::string::npos) == (i == 3));
    }

    // No journal, and a target nobody submits: each still reports once, as a failure.
    {
        CrawDumpExporter exporter;
        exporter.submit(target(output, 8, box), journal);
    }
    assert(box.poll().rfind("8\t0\tburst.craw\t", 0) == 0);
    { auto dropped = target(output, 9, box); }
    assert(box.poll() == "9\t0\tburst.craw\tcraw_dump_abandoned");
    assert(box.empty());

    std::filesystem::remove_all(directory);
    std::cout << "craw dump exporter ok\n";
}
