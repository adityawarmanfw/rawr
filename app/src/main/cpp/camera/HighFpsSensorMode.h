#pragma once

#include <algorithm>
#include <array>
#include <cstdint>
#include <map>
#include <iomanip>
#include <istream>
#include <ostream>
#include <optional>
#include <string>
#include <string_view>
#include <vector>

#include "camera/CameraRouting.h"

namespace rawrcam::camera {

// Video above 30 fps on a RAW stream. A camera can advertise a [60,60] AE range while its RAW stream stays at 30 fps,
// so a lens offers 60 fps only when its profile names the image area of the 60 fps sensor mode
// (image.cropEdgesHighFps), or when the phone has a MediaTek chip and one of the ways below is still open.
//
// On MediaTek phones a vendor key moves the sensor to its 60 fps mode, when it is set to 1 in the session parameters
// and on every request, and a video-encoder output is written beside the RAW one. Which key a phone wants is not
// something it says. Measured with a standalone Camera2 probe:
//  - cameraScenario: X200 Pro V2413 and V2405A, X300 V2515, X300 Pro V2502DA; hfpsMode does nothing there.
//  - hfpsMode: Redmi 25080RABDG, which lists no [60,60] range and still runs it.
// So the ways are tried in turn when 60 fps is first chosen on a lens. The first frames decide (HighFpsWatch), the
// picture inside the RAW buffer is measured, and the answer is kept (HighFpsMemory). Nothing works: 30 fps.
inline constexpr const char* kMtkCameraScenarioKey = "com.mediatek.seamlessfeature.cameraScenario";
inline constexpr const char* kMtkHfpsModeKey = "com.mediatek.streamingfeature.hfpsMode";
inline constexpr int32_t kHighFpsRate = 60;
inline constexpr std::pair<uint32_t, uint32_t> kHighFpsVideoSize{1920, 1080};
inline constexpr uint64_t kReaderUsageVideoEncode = 1ull << 16;  // AHARDWAREBUFFER_USAGE_VIDEO_ENCODE
inline constexpr uint32_t kHighFpsVideoImages = 6;
// A lens whose keys hold the sensor in one mode can't move to the 60 fps one (Xiaomi 17 Ultra tele: the HAL aborts).
inline constexpr const char* kQuicCurrentModeKey = "org.codeaurora.qcamera3.sensor_meta_data.current_mode";

struct HighFpsArea {
    uint32_t width = 0;
    uint32_t height = 0;
    bool operator==(const HighFpsArea& o) const { return width == o.width && height == o.height; }
};

// One way to run a lens at 60 fps.
struct HighFpsWay {
    bool scenario = false;  // kMtkCameraScenarioKey = 1
    bool hfps = false;      // kMtkHfpsModeKey = 1
    bool big = false;       // 3840x2160 encoder output instead of 1920x1080
    bool operator==(const HighFpsWay& o) const { return scenario == o.scenario && hfps == o.hfps && big == o.big; }
    [[nodiscard]] std::string name() const {
        return std::string(scenario ? "scenario" : "") + (scenario && hfps ? "+" : "") + (hfps ? "hfps" : "") +
               (!scenario && !hfps ? "range" : "") + (big ? "+4k" : "");
    }
    [[nodiscard]] int id() const { return (scenario ? 1 : 0) | (hfps ? 2 : 0) | (big ? 4 : 0); }
    [[nodiscard]] static HighFpsWay fromId(int id) { return {(id & 1) != 0, (id & 2) != 0, (id & 4) != 0}; }
    [[nodiscard]] int keys() const { return (scenario ? 1 : 0) + (hfps ? 1 : 0); }
};
inline constexpr std::pair<uint32_t, uint32_t> kHighFpsBigVideoSize{3840, 2160};

// What the phone and camera say, read when the lens is selected.
struct HighFpsFacts {
    bool mediatek = false;
    bool off = false;            // debug.rawr.high_fps = 0
    bool scenarioKnown = false;  // the vendor tag exists
    bool scenarioListed = false; // and is in the camera's request or session key list
    bool hfpsKnown = false;
    bool hfpsListed = false;
    bool bigVideo = false;       // 3840x2160 PRIVATE output
    bool fixedRange = false;     // [60,60] among the AE target ranges
};

// "mt6878", "MT6991V/..." or a maker name.
[[nodiscard]] inline bool isMediatek(std::string_view platformOrMaker) {
    std::string s(platformOrMaker);
    std::transform(s.begin(), s.end(), s.begin(), [](unsigned char c) { return c >= 'A' && c <= 'Z' ? char(c + 32) : char(c); });
    if (s == "mediatek" || s == "mtk") return true;
    return s.size() >= 6 && s[0] == 'm' && s[1] == 't' &&
           std::all_of(s.begin() + 2, s.begin() + 6, [](char c) { return c >= '0' && c <= '9'; });
}

// Rows of a 16:9 picture of the full width, on the safe side (whole steps of 32), for a sensor not measured yet.
// Never too tall on the phones seen: 2304, 2296, 2160 (whose picture is also narrower) and 1440.
[[nodiscard]] inline HighFpsArea assumedHighFpsArea(uint32_t rawWidth, uint32_t rawHeight, bool scenario) {
    if (scenario && rawWidth == 4080 && rawHeight == 3060) return {3840, 2160};
    const uint32_t rows = uint32_t(uint64_t(rawWidth) * 9 / 16) / 32 * 32;
    return {rawWidth, std::min(rows, rawHeight / 4 * 4)};
}

// The measured picture (first row, end row, end column) as an area to record; nullopt when it is no usable video
// picture. It starts in the first row and column on every phone seen.
[[nodiscard]] inline std::optional<HighFpsArea> highFpsAreaFrom(uint32_t firstRow, uint32_t endRow, uint32_t endColumn,
                                                                uint32_t rawWidth, uint32_t rawHeight) {
    if (firstRow > 1 || endRow > rawHeight || endColumn > rawWidth) return std::nullopt;
    const uint32_t height = endRow + 4 >= rawHeight ? rawHeight : endRow / 4 * 4;
    const uint32_t width = endColumn + 4 >= rawWidth ? rawWidth : endColumn / 4 * 4;
    if (width * 2 < rawWidth || uint64_t(height) * 32 < uint64_t(width) * 9) return std::nullopt;
    return HighFpsArea{width, height};
}

// A lens whose own keys already choose a sensor mode; a second choice beside it has never been tried.
[[nodiscard]] inline bool choosesSensorMode(const LensRoute& route) {
    return std::any_of(route.vendorKeys.begin(), route.vendorKeys.end(), [](const auto& k) {
        return k.enabled && (k.tag == kQuicCurrentModeKey || k.tag.find("forceSensorMode") != std::string::npos ||
                             k.tag.find("seamlessfeature") != std::string::npos);
    });
}

// The ways worth trying on this lens, likeliest first. `route.stream` is negotiated. Empty: not a lens for this.
[[nodiscard]] inline std::vector<HighFpsWay> highFpsWays(const LensRoute& route, const HighFpsFacts& facts) {
    if (!facts.mediatek || facts.off) return {};
    // Full-size modes and lenses with their own rate, companion or operating mode run as their profile says.
    if (route.highResLive || route.frameRate > 0 || route.companionSize || route.disableCompanion || route.opMode != 0 ||
        route.sessionParams == SessionParamsPolicy::None || route.sensorLayoutBlock > 1 || choosesSensorMode(route))
        return {};
    if (route.highFpsCropLeft || route.highFpsCropTop || route.highFpsCropRight || route.highFpsCropBottom) return {};
    std::vector<HighFpsWay> ways;
    const auto add = [&](bool scenario, bool hfps, bool big) {
        if (big && !facts.bigVideo) return;
        const HighFpsWay way{scenario, hfps, big};
        if (std::find(ways.begin(), ways.end(), way) == ways.end()) ways.push_back(way);
    };
    for (const bool big : {false, true}) {
        if (facts.scenarioListed) add(true, false, big);
        if (facts.hfpsListed) add(false, true, big);
    }
    if (facts.scenarioListed && facts.hfpsListed) add(true, true, false);
    // Some cameras take a key they do not list.
    if (facts.hfpsKnown) add(false, true, false);
    if (facts.scenarioKnown) add(true, false, false);
    if (facts.fixedRange) add(false, false, false);
    return ways;
}

// Highest video rate a lens offers. `wayOpen`: a way is proven or still to be tried.
[[nodiscard]] inline int32_t videoFpsMaxFor(const LensRoute& route, const HighFpsFacts& facts, bool wayOpen) {
    if (route.frameRate > 0) return 30;
    if (wayOpen) return kHighFpsRate;
    const bool namedArea = route.highFpsCropLeft || route.highFpsCropTop || route.highFpsCropRight || route.highFpsCropBottom;
    const bool heldMode = std::any_of(route.vendorKeys.begin(), route.vendorKeys.end(),
                                      [](const auto& k) { return k.enabled && k.tag == kQuicCurrentModeKey; });
    return facts.fixedRange && namedArea && !heldMode ? kHighFpsRate : 30;
}

// What was learned about each lens, kept across launches until a system update (the key holds the build).
class HighFpsMemory final {
   public:
    static constexpr int kCrashesToStop = 2;       // camera errors on one lens before the rest is left untried
    static constexpr int kInterruptionsToSkip = 2; // starts of a way that never came to an answer (app or phone died)

    struct Lens {
        std::optional<HighFpsWay> proven;
        HighFpsArea area{};       // measured; 0 = not measured
        std::vector<int> failed;  // HighFpsWay::id
        int crashes = 0;
        int trying = -1;          // way being tried, still set on load when the app died under it
        int interruptions = 0;
        bool failedNow = false;   // proven before, failed in this run of the app: 30 fps until the next one
    };

    [[nodiscard]] const Lens* find(const std::string& key) const {
        const auto it = lenses_.find(key);
        return it == lenses_.end() ? nullptr : &it->second;
    }
    // The way for the next 60 fps start; nullopt: none left.
    [[nodiscard]] std::optional<HighFpsWay> next(const std::string& key, const std::vector<HighFpsWay>& ways) const {
        const Lens* lens = find(key);
        if (!lens) return ways.empty() ? std::nullopt : std::optional(ways.front());
        if (lens->failedNow || ways.empty()) return std::nullopt;
        if (lens->proven) return lens->proven;
        if (lens->crashes >= kCrashesToStop) return std::nullopt;
        for (const auto& way : ways)
            if (std::find(lens->failed.begin(), lens->failed.end(), way.id()) == lens->failed.end()) return way;
        return std::nullopt;
    }
    void trying(const std::string& key, const HighFpsWay& way) {
        auto& lens = lenses_[key];
        if (!lens.proven) lens.trying = way.id();
    }
    void failed(const std::string& key, const HighFpsWay& way, bool crashed) {
        auto& lens = lenses_[key];
        lens.trying = -1;
        lens.interruptions = 0;
        if (lens.proven) {
            lens.failedNow = true;
            return;
        }
        if (crashed) ++lens.crashes;
        lens.failed.push_back(way.id());
    }
    void proven(const std::string& key, const HighFpsWay& way, HighFpsArea area) {
        auto& lens = lenses_[key];
        lens.trying = -1;
        lens.interruptions = 0;
        lens.proven = way;
        if (area.width) lens.area = area;
    }
    // The start ended for another reason (lens switch, app left): no answer, and nothing against the way.
    void leftOff(const std::string& key) {
        if (const auto it = lenses_.find(key); it != lenses_.end()) it->second.trying = -1;
    }

    void save(std::ostream& out) const {
        for (const auto& [key, l] : lenses_) {
            out << std::quoted(key) << ' ' << (l.proven ? l.proven->id() : -1) << ' ' << l.area.width << ' ' << l.area.height
                << ' ' << l.crashes << ' ' << l.trying << ' ' << l.interruptions << ' ' << l.failed.size();
            for (const int id : l.failed) out << ' ' << id;
            out << '\n';
        }
    }
    void load(std::istream& in) {
        std::string key;
        int proven = -1;
        size_t count = 0;
        for (Lens l; in >> std::quoted(key) >> proven >> l.area.width >> l.area.height >> l.crashes >> l.trying >>
                     l.interruptions >> count && count <= 16;
             l = {}) {
            l.failed.resize(count);
            for (int& id : l.failed) in >> id;
            if (!in) return;
            if (proven >= 0) l.proven = HighFpsWay::fromId(proven);
            if (l.trying >= 0) {
                if (++l.interruptions >= kInterruptionsToSkip) {
                    l.failed.push_back(l.trying);
                    l.interruptions = 0;
                }
                l.trying = -1;
            }
            lenses_[key] = std::move(l);
        }
    }

   private:
    std::map<std::string, Lens> lenses_;
};

// The image area of the 60 fps mode, unless the profile names its own. Only video above 30 fps uses it.
inline void applyHighFpsArea(LensRoute& route, const HighFpsArea& area) {
    if (route.highFpsCropLeft || route.highFpsCropTop || route.highFpsCropRight || route.highFpsCropBottom) return;
    route.highFpsCropRight = route.stream.width - area.width;
    route.highFpsCropBottom = route.stream.height - area.height;
}

// Turns a lens into its 60 fps session: the key, and the video-encoder output the mode needs on every request.
// The full-size photo stream is left out; video takes no full-size photos.
inline void applyHighFpsSession(LensRoute& route, const HighFpsWay& way) {
    const auto set = [&](const char* tag) {
        CameraKeySetting setting;
        setting.tag = tag;
        setting.scope = CameraKeySetting::Scope::SessionAndRequest;
        setting.values = {1};
        route.vendorKeys.push_back(std::move(setting));
    };
    if (way.scenario) set(kMtkCameraScenarioKey);
    if (way.hfps) set(kMtkHfpsModeKey);
    route.photoStream.reset();
    route.stopViewfinderForPhotos = false;
    route.separatePhotoSession = false;
    route.companionSize = way.big ? kHighFpsBigVideoSize : kHighFpsVideoSize;
    route.companionPrivate = true;
    route.companionTargeted = true;
    route.companionDetach = false;
    route.companionBufferUsage = kReaderUsageVideoEncode;
    route.companionBufferCount = kHighFpsVideoImages;
}

// Checks that a session switched with the key really runs near 60 fps. Fed with sensor timestamps, so a slow GPU
// does not count against the camera. Pure state: the caller supplies time and owns synchronization.
class HighFpsWatch final {
   public:
    static constexpr uint32_t kSettleFrames = 20;
    static constexpr uint32_t kMeasuredFrames = 45;
    static constexpr int64_t kFirstFrameMs = 5000;
    static constexpr int64_t kSlowPeriodNs = 22'000'000;  // under 45 fps
    static constexpr uint32_t kFailuresToCount = 3;

    enum class Outcome { None, Proven, Failed };

    void begin(uint64_t generation, int64_t nowMs) {
        *this = {};
        generation_ = generation;
        deadlineMs_ = nowMs + kFirstFrameMs;
    }
    void stop() { *this = {}; }
    [[nodiscard]] bool watching(uint64_t generation) const { return generation_ != 0 && generation == generation_; }
    [[nodiscard]] bool running() const { return generation_ != 0; }
    [[nodiscard]] const char* reason() const { return reason_; }
    [[nodiscard]] double measuredFps() const { return periodNs_ > 0 ? 1e9 / double(periodNs_) : 0.0; }

    // Frames seen so far; the picture is measured once the mode has settled.
    [[nodiscard]] bool settled() const { return frames_ >= kSettleFrames; }

    // `exposureNs` longer than the time between two frames: the phone fills up 30 real pictures a second.
    Outcome frame(uint64_t generation, int64_t sensorTimestampNs, int64_t exposureNs = 0) {
        if (!watching(generation) || sensorTimestampNs <= last_) return Outcome::None;
        const int64_t period = last_ > 0 ? sensorTimestampNs - last_ : 0;
        last_ = sensorTimestampNs;
        if (++frames_ <= kSettleFrames || period <= 0) return Outcome::None;
        periods_.push_back(period);
        exposures_.push_back(exposureNs);
        if (periods_.size() < kMeasuredFrames) return Outcome::None;
        std::nth_element(periods_.begin(), periods_.begin() + periods_.size() / 2, periods_.end());
        periodNs_ = periods_[periods_.size() / 2];
        std::nth_element(exposures_.begin(), exposures_.begin() + exposures_.size() / 2, exposures_.end());
        const int64_t exposure = exposures_[exposures_.size() / 2];
        generation_ = 0;
        if (periodNs_ <= kSlowPeriodNs && exposure > periodNs_ + periodNs_ / 20) {
            reason_ = "calculated_frames";
            return Outcome::Failed;
        }
        if (periodNs_ <= kSlowPeriodNs) return Outcome::Proven;
        reason_ = "stayed_slow";
        return Outcome::Failed;
    }
    Outcome tick(uint64_t generation, int64_t nowMs) {
        return watching(generation) && frames_ == 0 && nowMs >= deadlineMs_ ? fail("no_first_frame") : Outcome::None;
    }
    Outcome captureFailed(uint64_t generation) {
        return watching(generation) && frames_ == 0 && ++failures_ >= kFailuresToCount ? fail("capture_failed")
                                                                                       : Outcome::None;
    }
    Outcome deviceFailed(uint64_t generation) {
        return watching(generation) ? fail("device_error") : Outcome::None;
    }

   private:
    Outcome fail(const char* reason) {
        generation_ = 0;
        reason_ = reason;
        return Outcome::Failed;
    }
    uint64_t generation_ = 0;
    int64_t deadlineMs_ = 0;
    int64_t last_ = 0;
    int64_t periodNs_ = 0;
    uint32_t frames_ = 0;
    uint32_t failures_ = 0;
    const char* reason_ = "";
    std::vector<int64_t> periods_;
    std::vector<int64_t> exposures_;
};

}  // namespace rawrcam::camera
