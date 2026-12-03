// Observe the commands recorded by two readers of a leased burst frame. A
// layout transition would conflict with reads on another queue.
#include <rawr/raw_multiframe_output/MultiframeOutputAdapter.h>
#include <rawr/zsl_ring/RawImageRing.h>

#include <atomic>
#include <cstdint>
#include <cstdio>
#include <cstring>
#include <future>
#include <mutex>
#include <stdexcept>
#include <utility>

#include "vk_test_common.hpp"

namespace {
VkDevice device = VK_NULL_HANDLE;
std::atomic<bool> watch{false};
std::atomic<int> transitions{0}, copies{0}, copiesOutsideGeneral{0}, copiesWithoutBarrier{0};
thread_local bool madeVisible = false;  // the last barrier of this thread makes writes visible to a transfer read

template <typename F>
F real(const char* name) {
    return reinterpret_cast<F>(vkGetDeviceProcAddr(device, name));
}
void require(bool ok, const char* what) {
    if (!ok) throw std::runtime_error(what);
}
}  // namespace

extern "C" VKAPI_ATTR void VKAPI_CALL vkCmdPipelineBarrier(VkCommandBuffer command, VkPipelineStageFlags src,
                                                           VkPipelineStageFlags dst, VkDependencyFlags flags,
                                                           uint32_t memories, const VkMemoryBarrier* memory,
                                                           uint32_t buffers, const VkBufferMemoryBarrier* buffer,
                                                           uint32_t images, const VkImageMemoryBarrier* image) {
    if (watch) {
        for (uint32_t i = 0; i < images; ++i) transitions += image[i].oldLayout != image[i].newLayout;
        for (uint32_t i = 0; i < memories; ++i)
            madeVisible |=
                (memory[i].srcAccessMask & VK_ACCESS_TRANSFER_WRITE_BIT) && (src & VK_PIPELINE_STAGE_TRANSFER_BIT) &&
                (memory[i].dstAccessMask & VK_ACCESS_TRANSFER_READ_BIT) && (dst & VK_PIPELINE_STAGE_TRANSFER_BIT);
    }
    real<PFN_vkCmdPipelineBarrier>("vkCmdPipelineBarrier")(command, src, dst, flags, memories, memory, buffers, buffer,
                                                           images, image);
}
extern "C" VKAPI_ATTR void VKAPI_CALL vkCmdCopyImageToBuffer(VkCommandBuffer command, VkImage image,
                                                             VkImageLayout layout, VkBuffer buffer, uint32_t count,
                                                             const VkBufferImageCopy* region) {
    if (watch) {
        ++copies;
        copiesOutsideGeneral += layout != VK_IMAGE_LAYOUT_GENERAL;
        copiesWithoutBarrier += !std::exchange(madeVisible, false);
    }
    real<PFN_vkCmdCopyImageToBuffer>("vkCmdCopyImageToBuffer")(command, image, layout, buffer, count, region);
}

int main() {
    try {
        constexpr uint32_t W = 256, H = 128;
        auto c = vktest::ctx();
        device = c.dev;
        std::mutex queue;
        VkCommandPoolCreateInfo pi{};
        pi.sType = VK_STRUCTURE_TYPE_COMMAND_POOL_CREATE_INFO;
        pi.queueFamilyIndex = c.qf;
        VkCommandPool pool{};
        vktest::ck(vkCreateCommandPool(c.dev, &pi, nullptr, &pool), "pool");
        VkCommandBufferAllocateInfo ai{};
        ai.sType = VK_STRUCTURE_TYPE_COMMAND_BUFFER_ALLOCATE_INFO;
        ai.commandPool = pool;
        ai.level = VK_COMMAND_BUFFER_LEVEL_PRIMARY;
        ai.commandBufferCount = 1;
        VkCommandBuffer command{};
        vktest::ck(vkAllocateCommandBuffers(c.dev, &ai, &command), "command");
        // A frame in the ring, pushed as the viewfinder does.
        auto source = vktest::mkImg(
            c.pd, c.dev, W, H, VK_FORMAT_R16_UINT,
            VK_IMAGE_USAGE_TRANSFER_SRC_BIT | VK_IMAGE_USAGE_TRANSFER_DST_BIT | VK_IMAGE_USAGE_STORAGE_BIT);
        auto ring = std::make_shared<rawr::zsl_ring::RawImageRing>(c.pd, c.dev, W, H, 2);
        VkCommandBufferBeginInfo begin{};
        begin.sType = VK_STRUCTURE_TYPE_COMMAND_BUFFER_BEGIN_INFO;
        vktest::ck(vkBeginCommandBuffer(command, &begin), "begin");
        VkImageMemoryBarrier b{};
        b.sType = VK_STRUCTURE_TYPE_IMAGE_MEMORY_BARRIER;
        b.dstAccessMask = VK_ACCESS_TRANSFER_WRITE_BIT;
        b.oldLayout = VK_IMAGE_LAYOUT_UNDEFINED;
        b.newLayout = VK_IMAGE_LAYOUT_GENERAL;
        b.srcQueueFamilyIndex = b.dstQueueFamilyIndex = VK_QUEUE_FAMILY_IGNORED;
        b.image = source.i;
        b.subresourceRange = {VK_IMAGE_ASPECT_COLOR_BIT, 0, 1, 0, 1};
        vkCmdPipelineBarrier(command, VK_PIPELINE_STAGE_TOP_OF_PIPE_BIT, VK_PIPELINE_STAGE_TRANSFER_BIT, 0, 0, nullptr,
                             0, nullptr, 1, &b);
        VkClearColorValue value{};
        value.uint32[0] = 777;
        vkCmdClearColorImage(command, source.i, VK_IMAGE_LAYOUT_GENERAL, &value, 1, &b.subresourceRange);
        b.srcAccessMask = VK_ACCESS_TRANSFER_WRITE_BIT;
        b.dstAccessMask = VK_ACCESS_TRANSFER_READ_BIT;
        b.oldLayout = VK_IMAGE_LAYOUT_GENERAL;
        vkCmdPipelineBarrier(command, VK_PIPELINE_STAGE_TRANSFER_BIT, VK_PIPELINE_STAGE_TRANSFER_BIT, 0, 0, nullptr, 0,
                             nullptr, 1, &b);
        require(ring->recordPush(command, 1, 1000, source.i, VK_IMAGE_LAYOUT_GENERAL).has_value(), "push");
        vktest::ck(vkEndCommandBuffer(command), "end");
        VkSubmitInfo si{};
        si.sType = VK_STRUCTURE_TYPE_SUBMIT_INFO;
        si.commandBufferCount = 1;
        si.pCommandBuffers = &command;
        vktest::ck(vkQueueSubmit(c.q, 1, &si, VK_NULL_HANDLE), "submit");
        vktest::ck(vkQueueWaitIdle(c.q), "idle");
        ring->markReady(1);
        auto lease = ring->snapshot(1);
        const auto view = lease ? lease->gpuImage(1) : std::nullopt;
        require(view.has_value(), "lease");
        const VkImage frame = view->image;
        watch = true;
        const auto reader = [&] {
            rawr::raw_multiframe_output::MultiframeOutputAdapter adapter;
            adapter.initialize(
                c.pd, c.dev, c.qf,
                [&](const VkSubmitInfo& info, VkFence fence) {
                    std::lock_guard lock(queue);
                    vktest::ck(vkQueueSubmit(c.q, 1, &info, fence), "reader submit");
                },
                W, H);
            const auto out = adapter.readBase(frame);
            require(out.pixels.size() == size_t(W) * H * sizeof(uint16_t), "readback size");
            for (size_t offset = 0; offset < out.pixels.size(); offset += sizeof(uint16_t)) {
                uint16_t pixel;
                std::memcpy(&pixel, out.pixels.data() + offset, sizeof(pixel));
                require(pixel == 777, "readback contents");
            }
        };
        auto first = std::async(std::launch::async, reader);
        auto second = std::async(std::launch::async, reader);
        first.get();
        second.get();
        watch = false;
        require(copies == 2, "readbacks not watched");
        require(transitions == 0, "a readback changed the layout of a frame another thread reads");
        require(copiesOutsideGeneral == 0, "a readback copied outside GENERAL");
        require(copiesWithoutBarrier == 0, "a readback does not see the ring's push");
        lease.reset();
        ring.reset();
        vktest::delImg(c.dev, source);
        vkDestroyCommandPool(c.dev, pool, nullptr);
        vktest::delCtx(c);
        std::puts("ring_readback_vulkan_test passed");
        return 0;
    } catch (const std::exception& e) {
        std::fprintf(stderr, "ring_readback_vulkan_test: %s\n", e.what());
        return 1;
    }
}
