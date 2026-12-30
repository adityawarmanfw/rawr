#pragma once

#include <cstdint>
#include <string>

#include "metadata/FrameMetadataSnapshot.h"

namespace rawrcam::encoding::craw {

// The canonical "key<TAB>values" form of one frame's capture metadata, read back by the replay tool.
std::string serializeFrameMetadataTsv(std::uint64_t frameId, const rawrcam::metadata::FrameMetadataSnapshot& metadata);

}  // namespace rawrcam::encoding::craw
