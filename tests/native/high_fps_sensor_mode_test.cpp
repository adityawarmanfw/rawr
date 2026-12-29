#include "camera/HighFpsSensorMode.h"

#undef NDEBUG
#include <cassert>
#include <sstream>

#include "camera/SessionRecipe.h"
#include "imaging/RawPixelSource.h"

using namespace rawrcam::camera;
using Ways = std::vector<HighFpsWay>;
using Outcome = HighFpsWatch::Outcome;

namespace {
constexpr HighFpsWay kScenario{true, false, false};
constexpr HighFpsWay kHfps{false, true, false};

LensRoute lens(uint32_t width, uint32_t height) {
    LensRoute r;
    r.lensId = "1x";
    r.cameraId = "2";
    r.stream.width = width;
    r.stream.height = height;
    return r;
}
HighFpsFacts facts(bool scenario, bool hfps, bool big, bool range) {
    return {true, false, scenario, scenario, hfps, hfps, big, range};
}
std::string names(const Ways& ways) {
    std::string s;
    for (const auto& w : ways) s += (s.empty() ? "" : ",") + w.name();
    return s;
}

void ways() {
    const auto r = lens(4080, 3060);
    assert(names(highFpsWays(r, facts(true, true, true, true))) ==
           "scenario,hfps,scenario+4k,hfps+4k,scenario+hfps,range");
    assert(names(highFpsWays(r, facts(false, true, false, false))) == "hfps");  // Redmi: lists no [60,60]
    auto unlisted = facts(false, false, false, false);
    unlisted.hfpsKnown = unlisted.scenarioKnown = true;
    assert(names(highFpsWays(r, unlisted)) == "hfps,scenario");
    assert(highFpsWays(r, facts(false, false, true, false)).empty());

    auto other = facts(true, true, true, true);
    other.mediatek = false;
    assert(highFpsWays(r, other).empty() && videoFpsMaxFor(r, other, false) == 30);
    auto off = facts(true, true, true, true);
    off.off = true;
    assert(highFpsWays(r, off).empty());

    // Lenses that run as their profile says.
    const auto closed = [&](auto change) {
        auto own = r;
        change(own);
        return highFpsWays(own, facts(true, true, true, true)).empty();
    };
    assert(closed([](LensRoute& l) { l.frameRate = 24; }));
    assert(closed([](LensRoute& l) { l.highResLive = true; }));
    assert(closed([](LensRoute& l) { l.companionSize = {640, 480}; }));
    assert(closed([](LensRoute& l) { l.highFpsCropBottom = 512; }));
    assert(closed([](LensRoute& l) {
        l.vendorKeys.push_back({"vivo.control.forceSensorMode", CameraKeySetting::Type::Int32, CameraKeySetting::Scope::Session, {1}});
    }));

    assert(isMediatek("mt6878") && isMediatek("MT6991V/TCZA") && isMediatek("Mediatek") && isMediatek("MTK"));
    assert(!isMediatek("kalama") && !isMediatek("mt") && !isMediatek("mtabcd") && !isMediatek(""));
}

void profileArea() {
    // A profile that names the 60 fps image area offers it without a way (Xiaomi 17 Ultra).
    auto r = lens(4096, 3072);
    r.highFpsCropBottom = 512;
    HighFpsFacts f{};
    f.fixedRange = true;
    assert(videoFpsMaxFor(r, f, false) == 60);
    r.vendorKeys.push_back({kQuicCurrentModeKey, CameraKeySetting::Type::Int32, CameraKeySetting::Scope::Session, {6}});
    assert(videoFpsMaxFor(r, f, false) == 30);  // the key holds the sensor in a 30 fps mode
}

void area() {
    // Assumed before it is measured: never taller or wider than the picture the phones really sent.
    struct Seen { uint32_t w, h; bool scenario; uint32_t pictureW, pictureH; };
    for (const Seen& s : {Seen{4096, 3072, true, 4096, 2304}, Seen{4080, 3072, true, 4080, 2296}, Seen{4080, 3060, true, 3840, 2160},
                          Seen{4080, 3060, false, 4080, 2304}, Seen{2592, 1944, false, 2592, 1440}}) {
        const auto a = assumedHighFpsArea(s.w, s.h, s.scenario);
        assert(a.width <= s.pictureW && a.height <= s.pictureH && a.height + 32 >= s.pictureH);
        assert(highFpsAreaFrom(0, s.pictureH, s.pictureW, s.w, s.h) == (HighFpsArea{s.pictureW, s.pictureH}));
        auto r = lens(s.w, s.h);
        applyHighFpsArea(r, {s.pictureW, s.pictureH});
        assert(r.highFpsCropRight == s.w - s.pictureW && r.highFpsCropBottom == s.h - s.pictureH);
        assert(r.highFpsCropLeft == 0 && r.highFpsCropTop == 0);
    }
    assert(highFpsAreaFrom(0, 3060, 4080, 4080, 3060) == (HighFpsArea{4080, 3060}));
    assert(highFpsAreaFrom(0, 2299, 4080, 4080, 3060) == (HighFpsArea{4080, 2296}));  // whole colour patterns
    assert(!highFpsAreaFrom(300, 2700, 4080, 4080, 3060));  // not from the first row
    assert(!highFpsAreaFrom(0, 700, 4080, 4080, 3060) && !highFpsAreaFrom(0, 2304, 1000, 4080, 3060));
}

void measured() {
    using namespace rawrcam::imaging;
    std::vector<uint16_t> px(4080 * 3060, 0);
    const auto fill = [&](uint32_t w, uint32_t h) {
        std::fill(px.begin(), px.end(), uint16_t(0));
        for (uint32_t y = 0; y < h; ++y) std::fill_n(px.begin() + size_t(y) * 4080, w, uint16_t(64));
    };
    const RawPixelSource source{reinterpret_cast<const uint8_t*>(px.data()), RawPixelFormat::Raw16, 4080, 3060, 8160};
    fill(3840, 2160);
    auto e = rawPictureExtent(source);
    assert(e && e->firstRow == 0 && e->endRow == 2160 && e->endColumn == 3840);
    fill(4080, 3060);
    e = rawPictureExtent(source);
    assert(e && e->endRow == 3060 && e->endColumn == 4080);
    fill(0, 0);
    assert(!rawPictureExtent(source));
}

void session() {
    for (const auto& way : {HighFpsWay{true, false, false}, HighFpsWay{false, true, true}, HighFpsWay{true, true, false}, HighFpsWay{}}) {
        auto r = lens(4096, 3072);
        r.photoStream = rawrcam::geometry::RawStreamPreference{};
        r.stopViewfinderForPhotos = true;
        applyHighFpsSession(r, way);
        assert(int(r.vendorKeys.size()) == way.keys());
        for (const auto& k : r.vendorKeys) {
            assert(k.values == std::vector<double>{1});
            assert(keyAppliesIn(k.scope, CameraKeySetting::Scope::Session) && keyAppliesIn(k.scope, CameraKeySetting::Scope::Request));
        }
        const auto recipe = resolveSessionRecipe(r, {});
        assert(recipe.companion && recipe.companion->required && !recipe.companion->detach && recipe.companion->targeted);
        assert(recipe.companion->privateFormat && recipe.companion->usage == kReaderUsageVideoEncode);
        assert(recipe.companion->size == (way.big ? kHighFpsBigVideoSize : kHighFpsVideoSize));
        assert(!r.photoStream && recipe.still == StillStrategy::Direct);
    }
}

void memory() {
    const Ways ways{kScenario, kHfps, {true, true, false}};
    HighFpsMemory m;
    assert(m.next("a", ways) == kScenario && !m.next("a", {}));
    m.trying("a", kScenario);
    m.failed("a", kScenario, false);
    assert(m.next("a", ways) == kHfps);
    m.trying("a", kHfps);
    m.leftOff("a");
    assert(m.next("a", ways) == kHfps);
    m.proven("a", kHfps, {4080, 2304});
    // Two camera errors end the search.
    m.failed("b", kScenario, true);
    assert(m.next("b", ways) == kHfps);
    m.failed("b", kHfps, true);
    assert(!m.next("b", ways));
    // Every way failed.
    for (const auto& w : ways) m.failed("c 1", w, false);
    assert(!m.next("c 1", ways));
    m.trying("d", kScenario);

    const auto reload = [](const HighFpsMemory& from) {
        std::stringstream io;
        from.save(io);
        HighFpsMemory to;
        to.load(io);
        return to;
    };
    auto n = reload(m);
    assert(n.next("a", ways) == kHfps && n.find("a")->area == (HighFpsArea{4080, 2304}));
    assert(!n.next("b", ways) && !n.next("c 1", ways));
    // The app died under a way: asked once more, then skipped.
    assert(n.next("d", ways) == kScenario);
    n.trying("d", kScenario);
    n = reload(n);
    assert(n.next("d", ways) == kHfps);
    // A proven way that fails later: 30 fps in this run, asked again in the next one.
    n.failed("a", kHfps, true);
    assert(!n.next("a", ways) && reload(n).next("a", ways) == kHfps);
    std::stringstream broken("\"x\" 3 nonsense");
    HighFpsMemory z;
    z.load(broken);
    assert(z.next("x", ways) == kScenario);
}

Outcome run(HighFpsWatch& watch, int64_t periodNs, int frames, int64_t exposureNs = 0) {
    auto last = Outcome::None;
    for (int i = 1; i <= frames && last == Outcome::None; ++i) last = watch.frame(7, i * periodNs, exposureNs);
    return last;
}

void watch() {
    using O = Outcome;
    HighFpsWatch w;
    w.begin(7, 0);
    assert(!w.settled() && run(w, 16'666'667, 200, 16'300'000) == O::Proven && w.settled() && !w.running());
    assert(w.measuredFps() > 59.9 && w.measuredFps() < 60.1);
    assert(w.deviceFailed(7) == O::None);  // proven: later errors take the ordinary restart
    w.begin(7, 0);
    assert(run(w, 33'333'333, 200) == O::Failed);
    w.begin(7, 0);
    assert(run(w, 16'666'667, 200, 33'000'000) == O::Failed);  // 60 pictures a second from 30 exposures
    w.begin(7, 0);
    assert(w.tick(7, HighFpsWatch::kFirstFrameMs - 1) == O::None && w.tick(7, HighFpsWatch::kFirstFrameMs) == O::Failed);
    w.begin(7, 0);
    assert(w.captureFailed(7) == O::None && w.captureFailed(7) == O::None && w.captureFailed(7) == O::Failed);
    w.begin(7, 0);
    assert(w.deviceFailed(6) == O::None && w.deviceFailed(7) == O::Failed);
    w.begin(7, 0);
    w.stop();
    assert(w.tick(0, 1'000'000) == O::None);
    // A slow start (30 fps while the sensor switches) does not decide.
    w.begin(7, 0);
    int64_t t = 0;
    for (uint32_t i = 0; i < HighFpsWatch::kSettleFrames; ++i) assert(w.frame(7, t += 33'333'333) == O::None);
    O last = O::None;
    for (int i = 0; i < 60 && last == O::None; ++i) last = w.frame(7, t += 16'666'667);
    assert(last == O::Proven);
}
}  // namespace

int main() {
    ways();
    profileArea();
    area();
    measured();
    session();
    memory();
    watch();
}
