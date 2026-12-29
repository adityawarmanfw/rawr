// Hot pixel removal (HotPixelRemoval.h) on a synthetic burst: nine flat RGGB frames with a gradient of levels, holding
//  - a stuck pixel and a clump of three pixels (defects: replaced in every frame by their same-colour median),
//  - a small blurred light and a one-pixel line (real detail: untouched).
// Nine frames so the sum takes two passes.
#include <rawr/raw_gpu_pipeline/HotPixelRemoval.h>

#include <algorithm>
#include <cmath>
#include <cstdint>
#include <cstdio>
#include <cstring>
#include <stdexcept>
#include <vector>

#include "vk_test_common.hpp"
namespace {
constexpr std::uint32_t W = 96, H = 64, N = 9;
constexpr std::uint16_t kLevel = 80;  // 16 codes above the black level of 64
std::vector<std::uint16_t> scene(std::uint32_t frame) {
    std::vector<std::uint16_t> f(W * H, kLevel);
    const auto set = [&](std::uint32_t x, std::uint32_t y, int v) { f[y * W + x] = std::uint16_t(v); };
    set(20, 20, 300 + int(frame));   // stuck pixel
    set(48, 20, 220);                // clump
    set(49, 20, 210);
    set(48, 21, 200);
    for (int dy = -3; dy <= 3; ++dy)  // a small light, blurred as a lens would
        for (int dx = -3; dx <= 3; ++dx)
            set(std::uint32_t(24 + dx), std::uint32_t(44 + dy), kLevel + int(std::lround(200.0 * std::exp(-(dx * dx + dy * dy) / 3.0))));
    for (std::uint32_t x = 56; x < 84; ++x) set(x, 45, 200);  // a thin line
    return f;
}
}  // namespace

int main() {
    using namespace rawr::raw_gpu_pipeline;
    try {
        auto c = vktest::ctx();
        VkCommandPool pool{};
        VkCommandPoolCreateInfo pi{VK_STRUCTURE_TYPE_COMMAND_POOL_CREATE_INFO};
        pi.flags = VK_COMMAND_POOL_CREATE_RESET_COMMAND_BUFFER_BIT;
        pi.queueFamilyIndex = c.qf;
        vktest::ck(vkCreateCommandPool(c.dev, &pi, nullptr, &pool), "pool");
        VkCommandBufferAllocateInfo ai{VK_STRUCTURE_TYPE_COMMAND_BUFFER_ALLOCATE_INFO};
        ai.commandPool = pool;
        ai.level = VK_COMMAND_BUFFER_LEVEL_PRIMARY;
        ai.commandBufferCount = 1;
        VkCommandBuffer cmd{};
        vktest::ck(vkAllocateCommandBuffers(c.dev, &ai, &cmd), "cmd");
        const auto oneShot = [&](auto&& record) {
            vktest::ck(vkResetCommandBuffer(cmd, 0), "reset");
            VkCommandBufferBeginInfo bi{VK_STRUCTURE_TYPE_COMMAND_BUFFER_BEGIN_INFO};
            vktest::ck(vkBeginCommandBuffer(cmd, &bi), "begin");
            record();
            vktest::ck(vkEndCommandBuffer(cmd), "end");
            VkSubmitInfo si{VK_STRUCTURE_TYPE_SUBMIT_INFO};
            si.commandBufferCount = 1;
            si.pCommandBuffers = &cmd;
            vktest::ck(vkQueueSubmit(c.q, 1, &si, VK_NULL_HANDLE), "submit");
            vktest::ck(vkQueueWaitIdle(c.q), "wait");
        };
        const VkMemoryPropertyFlags host = VK_MEMORY_PROPERTY_HOST_VISIBLE_BIT | VK_MEMORY_PROPERTY_HOST_COHERENT_BIT;
        const auto mapped = [&](const vktest::Buf& b) {
            void* p = nullptr;
            vktest::ck(vkMapMemory(c.dev, b.m, 0, b.size, 0, &p), "map");
            return p;
        };
        const VkBufferUsageFlags usage = VK_BUFFER_USAGE_STORAGE_BUFFER_BIT;
        auto sum = vktest::mkBuf(c.pd, c.dev, VkDeviceSize(W) * H * 4u, usage, host);
        auto list = vktest::mkBuf(c.pd, c.dev, hot_pixels::kListBytes, usage, host);
        auto values = vktest::mkBuf(c.pd, c.dev, hot_pixels::kValueBytes, usage, host);
        auto staging = vktest::mkBuf(c.pd, c.dev, VkDeviceSize(W) * H * 2u,
                                     VK_BUFFER_USAGE_TRANSFER_SRC_BIT | VK_BUFFER_USAGE_TRANSFER_DST_BIT, host);
        auto* bytes = static_cast<std::uint16_t*>(mapped(staging));
        VkBufferImageCopy copy{};
        copy.imageSubresource = {VK_IMAGE_ASPECT_COLOR_BIT, 0, 0, 1};
        copy.imageExtent = {W, H, 1};
        std::vector<vktest::Img> images;
        std::vector<VkImageView> views;
        for (std::uint32_t k = 0; k < N; ++k) {
            images.push_back(vktest::mkImg(c.pd, c.dev, W, H, VK_FORMAT_R16_UINT,
                                           VK_IMAGE_USAGE_STORAGE_BIT | VK_IMAGE_USAGE_TRANSFER_DST_BIT |
                                               VK_IMAGE_USAGE_TRANSFER_SRC_BIT));
            views.push_back(images.back().v);
            const auto f = scene(k);
            std::memcpy(bytes, f.data(), f.size() * 2u);
            oneShot([&] {
                VkImageMemoryBarrier b{VK_STRUCTURE_TYPE_IMAGE_MEMORY_BARRIER};
                b.dstAccessMask = VK_ACCESS_TRANSFER_WRITE_BIT;
                b.newLayout = VK_IMAGE_LAYOUT_GENERAL;
                b.srcQueueFamilyIndex = b.dstQueueFamilyIndex = VK_QUEUE_FAMILY_IGNORED;
                b.image = images.back().i;
                b.subresourceRange = {VK_IMAGE_ASPECT_COLOR_BIT, 0, 1, 0, 1};
                vkCmdPipelineBarrier(cmd, VK_PIPELINE_STAGE_ALL_COMMANDS_BIT, VK_PIPELINE_STAGE_ALL_COMMANDS_BIT, 0, 0, nullptr, 0,
                                     nullptr, 1, &b);
                vkCmdCopyBufferToImage(cmd, staging.b, images.back().i, VK_IMAGE_LAYOUT_GENERAL, 1, &copy);
            });
        }
        VulkanExecutor executor;
        executor.initialize(c.dev, false);
        executor.beginBatch();
        *static_cast<std::uint32_t*>(mapped(list)) = 0u;
        oneShot([&] {
            hot_pixels::recordSum(executor, cmd, views.data(), 8u, sum.b, W, H, true);
            hot_pixels::recordSum(executor, cmd, views.data() + 8, N - 8u, sum.b, W, H, false);
            hot_pixels::recordFind(executor, cmd, sum.b, list.b, {{64.0f, 64.0f, 64.0f, 64.0f}, 1023.0f}, N, W, H, 0u, H);
        });
        void* listData = nullptr;
        vkUnmapMemory(c.dev, list.m);
        vktest::ck(vkMapMemory(c.dev, list.m, 0, list.size, 0, &listData), "map list");
        const auto* found = static_cast<const std::uint32_t*>(listData);
        const std::uint32_t sites = found[0];
        std::vector<std::uint32_t> unique(found + 1, found + 1 + std::min(sites, hot_pixels::kListCapacity));
        std::sort(unique.begin(), unique.end());
        unique.erase(std::unique(unique.begin(), unique.end()), unique.end());
        const std::vector<std::uint32_t> expected{20u * W + 20u, 20u * W + 48u, 20u * W + 49u, 21u * W + 48u};
        std::vector<std::uint32_t> sortedExpected = expected;
        std::sort(sortedExpected.begin(), sortedExpected.end());
        bool ok = unique == sortedExpected;
        if (!ok)
            for (const auto s : unique) std::fprintf(stderr, "listed %u,%u\n", s % W, s / W);
        for (std::uint32_t k = 0; k < N && ok; ++k) {
            executor.beginBatch();
            oneShot([&] {
                hot_pixels::recordRepair(executor, cmd, views[k], list.b, values.b, W, sites);
                VkMemoryBarrier toCopy{VK_STRUCTURE_TYPE_MEMORY_BARRIER};
                toCopy.srcAccessMask = VK_ACCESS_SHADER_WRITE_BIT;
                toCopy.dstAccessMask = VK_ACCESS_TRANSFER_READ_BIT;
                vkCmdPipelineBarrier(cmd, VK_PIPELINE_STAGE_COMPUTE_SHADER_BIT, VK_PIPELINE_STAGE_TRANSFER_BIT, 0, 1, &toCopy, 0,
                                     nullptr, 0, nullptr);
                vkCmdCopyImageToBuffer(cmd, images[k].i, VK_IMAGE_LAYOUT_GENERAL, staging.b, 1, &copy);
            });
            auto want = scene(k);
            for (const auto s : expected) want[s] = kLevel;
            if (std::memcmp(bytes, want.data(), want.size() * 2u) != 0) {
                ok = false;
                for (std::uint32_t i = 0; i < W * H; ++i)
                    if (bytes[i] != want[i]) std::fprintf(stderr, "frame %u at %u,%u: %u, want %u\n", k, i % W, i / W, bytes[i], want[i]);
            }
        }
        executor.reset();
        for (auto& image : images) vktest::delImg(c.dev, image);
        for (auto* b : {&sum, &list, &values, &staging}) vktest::delBuf(c.dev, *b);
        vkDestroyCommandPool(c.dev, pool, nullptr);
        vktest::delCtx(c);
        std::printf("rexture hot pixel removal: %s (%u entries)\n", ok ? "PASS" : "FAIL", sites);
        return ok ? 0 : 1;
    } catch (const std::exception& e) {
        std::fprintf(stderr, "rexture hot pixel removal: %s\n", e.what());
        return 1;
    }
}
