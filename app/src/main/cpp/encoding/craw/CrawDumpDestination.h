#pragma once

#include <string>

#include "encoding/OutputFd.h"

namespace rawrcam::encoding::craw {

// Where one burst's .craw dump goes: a file the app opened before the capture. Empty: no dump requested.
struct CrawDumpDestination {
    OutputFd fd;
    std::string displayName;
};

}  // namespace rawrcam::encoding::craw
