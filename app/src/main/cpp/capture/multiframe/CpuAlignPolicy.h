#pragma once

#include <mutex>
#include <string>

namespace rawrcam::capture::multiframe {

// When the CPU aligns companions while the GPU merges earlier ones. The CPU path only pays where the GPU's alignment is slow
// (a mid-range or low-end GPU); on a fast GPU it costs a little (Apple M5: +3.5%, V2562 trial: 0..4%). So by default
// the choice follows the GPU's own measured alignment cost, learned from the phone's previous merges and kept across runs.
//
// Mode comes from the property debug.rawr.mf_cpu_align: unset or "auto" = by cost, "off" or 0 = never, "on" = always with
// the fast cores, N = always with N threads.
class CpuAlignPolicy final {
   public:
    enum class Mode { Auto, Off, On };
    struct Decision {
        bool enabled = false;
        int threads = 0;
        const char* reason = "";
    };

    // GPU alignment + prepare time per companion per megapixel at or above which the CPU is worth using (ms / MP). Measured: a
    // V2562 (Adreno 840) sits at 1.7 ms/MP cool and 2.2 hot, where the CPU path gains about 5% of the merge time (the Mac
    // emulation broke even near 1.6 and gained 28% at 2.4..3.2, 41-49% beyond); a Mali-G615 sits near 80. So only a clearly slow
    // GPU switches it on by itself.
    static constexpr double kGateMsPerMegapixel = 3.0;
    static constexpr int kMinFastCores = 2, kMaxThreads = 4;

    // Pure decision. gpuMsPerMegapixel < 0 = not known yet (first shots on a phone): the GPU does the alignment.
    // forcedThreads > 0 only with Mode::On.
    static Decision decide(Mode mode, int forcedThreads, double gpuMsPerMegapixel, int fastCores);
    // Exponential average used for the stored cost; previous < 0 = none yet.
    static double blend(double previous, double sample);

    // Cores whose capacity is at least 60% of the strongest core's (cpu_capacity, else the maximum frequency).
    static int fastCoreCount();
    static Mode modeFromProperty(int& forcedThreads);

    static CpuAlignPolicy& instance();
    void setStoragePath(std::string path);
    // After a merge: the GPU's alignment + prepare time per companion per megapixel (only from GPU-aligned companions).
    void recordGpuAlignment(double msPerMegapixel);
    [[nodiscard]] double gpuMsPerMegapixel();
    // The decision for the next burst, from the property, the stored cost and this phone's cores.
    Decision decideNow();

   private:
    void loadLocked();
    std::mutex mutex_;
    std::string path_;
    double ema_ = -1.0;
    bool loaded_ = false;
};

}  // namespace rawrcam::capture::multiframe
