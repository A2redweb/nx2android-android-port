#!/usr/bin/env python3
"""Install FSR 1 EASU into the pinned Android Vulkan presentation path.

The patch is deliberately anchored to the pinned upstream layout. If that layout
changes, setup fails loudly instead of shipping a partially patched renderer.
"""
from pathlib import Path


def _replace_once(source, old, new, label, marker=None):
    count = source.count(old)
    if count == 0 and marker and marker in source:
        return source, "already"
    if count != 1:
        raise RuntimeError(f"{label}: expected one source anchor, found {count}")
    return source.replace(old, new, 1), "ok"


def apply(repo, payload):
    repo = Path(repo)
    payload = Path(payload)
    shader_dir = repo / "nxnative/dm/android/shaders"
    shader_dir.mkdir(parents=True, exist_ok=True)

    for name in ("ffx_a.h", "ffx_fsr1.h", "sr.vert", "sr.frag"):
        source = payload / "vendor/fsr1" / name
        if not source.is_file():
            raise FileNotFoundError(f"FSR 1 source is missing: {source}")
        (shader_dir / name).write_text(source.read_text(encoding="utf-8"), encoding="utf-8", newline="\n")

    build_path = repo / "nxnative/dm/android/build.py"
    build = build_path.read_text(encoding="utf-8")
    if "GL_SRC = sorted(p for" in build or "for sh in sorted(p for" in build:
        state = "already"
    else:
        build, state = _replace_once(
            build,
            "for sh in sorted((DM / 'android/shaders').glob('*.*')):",
            "for sh in sorted(p for p in (DM / 'android/shaders').iterdir() if p.suffix in ('.vert', '.frag', '.comp')):",
            "FSR shader source filter",
        )
    print(f"FSR shader source filter: {state}")
    build, state = _replace_once(
        build,
        "subprocess.run([str(GLSLC), '--target-env=vulkan1.1', '-O', str(sh), '-o', str(spv)], check=True)",
        "subprocess.run([str(GLSLC), '--target-env=vulkan1.1', '-O', '-I', str(sh.parent), str(sh), '-o', str(spv)], check=True)  # NX2A_FSR1_INCLUDE",
        "FSR GLSL include path", "NX2A_FSR1_INCLUDE",
    )
    print(f"FSR GLSL include path: {state}")
    build_path.write_text(build, encoding="utf-8", newline="\n")

    present_path = repo / "nxnative/dm/android/gfx_vk_present.c"
    present = present_path.read_text(encoding="utf-8")
    include_anchor = '#include "overlay_frag.spv.h"'
    include_replacement = include_anchor + '\n#include "sr_vert.spv.h"\n#include "sr_frag.spv.h"'
    present, state = _replace_once(present, include_anchor, include_replacement, "FSR shader headers", '#include "sr_vert.spv.h"')
    print(f"FSR shader headers: {state}")

    pipeline = r"""
// ---- FSR 1 EASU presentation pass. It reads the game's completed image and
// reconstructs it directly into the swapchain image. If any Vulkan object is
// unsupported, the caller falls back to the native linear blit.
static struct {
    VkDescriptorSetLayout dsl;
    VkPipelineLayout layout;
    VkDescriptorPool pool;
    VkDescriptorSet set[8];
    VkSampler samp;
    VkPipeline pipe;
    VkFormat pfmt;
} g_sr;
static int g_sr_dead;
typedef struct {
    float vp[4], dst[4], uv[4], flip, sharp;
    uint32_t pad[2], con[16];
} sr_push;   // NX2A_FSR1_EASU

static uint32_t sr_fsr1_bits(float value) {
    union { float f; uint32_t u; } bits;
    bits.f = value;
    return bits.u;
}

static void sr_fsr1_constants(sr_push *p, float viewport_w, float viewport_h,
                              float image_w, float image_h, float output_w,
                              float output_h, float offset_x, float offset_y) {
    float sx = viewport_w / output_w;
    float sy = viewport_h / output_h;
    p->con[0] = sr_fsr1_bits(sx);
    p->con[1] = sr_fsr1_bits(sy);
    p->con[2] = sr_fsr1_bits(0.5f * sx - 0.5f + offset_x);
    p->con[3] = sr_fsr1_bits(0.5f * sy - 0.5f + offset_y);
    p->con[4] = sr_fsr1_bits(1.0f / image_w);
    p->con[5] = sr_fsr1_bits(1.0f / image_h);
    p->con[6] = sr_fsr1_bits(1.0f / image_w);
    p->con[7] = sr_fsr1_bits(-1.0f / image_h);
    p->con[8] = sr_fsr1_bits(-1.0f / image_w);
    p->con[9] = sr_fsr1_bits(2.0f / image_h);
    p->con[10] = sr_fsr1_bits(1.0f / image_w);
    p->con[11] = sr_fsr1_bits(2.0f / image_h);
    p->con[12] = 0;
    p->con[13] = sr_fsr1_bits(4.0f / image_h);
    p->con[14] = p->con[15] = 0;
}

static int sr_on(void) {
    static int enabled = -1;
    if (enabled < 0) {
        const char *value = getenv("DM_VK_SR");
        enabled = value ? atoi(value) != 0 : 1;
    }
    return enabled;
}

static int sr_ready(uint32_t slot, vkimg_t *im) {
    if (g_sr_dead) return 0;
    if (!g_sr.dsl) {
        VkDescriptorSetLayoutBinding binding = {
            0, VK_DESCRIPTOR_TYPE_COMBINED_IMAGE_SAMPLER, 1,
            VK_SHADER_STAGE_FRAGMENT_BIT, NULL
        };
        VkDescriptorSetLayoutCreateInfo layout_info = {
            VK_STRUCTURE_TYPE_DESCRIPTOR_SET_LAYOUT_CREATE_INFO, NULL, 0, 1, &binding
        };
        VkPushConstantRange push_range = {
            VK_SHADER_STAGE_VERTEX_BIT | VK_SHADER_STAGE_FRAGMENT_BIT, 0, sizeof(sr_push)
        };
        VkSamplerCreateInfo sampler_info = {
            VK_STRUCTURE_TYPE_SAMPLER_CREATE_INFO, NULL, 0,
            VK_FILTER_LINEAR, VK_FILTER_LINEAR, VK_SAMPLER_MIPMAP_MODE_NEAREST,
            VK_SAMPLER_ADDRESS_MODE_CLAMP_TO_EDGE, VK_SAMPLER_ADDRESS_MODE_CLAMP_TO_EDGE,
            VK_SAMPLER_ADDRESS_MODE_CLAMP_TO_EDGE
        };
        VkDescriptorPoolSize pool_size = {VK_DESCRIPTOR_TYPE_COMBINED_IMAGE_SAMPLER, 8};
        VkDescriptorPoolCreateInfo pool_info = {
            VK_STRUCTURE_TYPE_DESCRIPTOR_POOL_CREATE_INFO, NULL, 0, 8, 1, &pool_size
        };
        VkResult result = vkCreateDescriptorSetLayout(V.dev, &layout_info, NULL, &g_sr.dsl);
        if (!result) {
            VkPipelineLayoutCreateInfo pipeline_layout = {
                VK_STRUCTURE_TYPE_PIPELINE_LAYOUT_CREATE_INFO, NULL, 0,
                1, &g_sr.dsl, 1, &push_range
            };
            result = vkCreatePipelineLayout(V.dev, &pipeline_layout, NULL, &g_sr.layout);
        }
        if (!result) result = vkCreateSampler(V.dev, &sampler_info, NULL, &g_sr.samp);
        if (!result) result = vkCreateDescriptorPool(V.dev, &pool_info, NULL, &g_sr.pool);
        if (!result) {
            VkDescriptorSetLayout layouts[8] = {
                g_sr.dsl, g_sr.dsl, g_sr.dsl, g_sr.dsl,
                g_sr.dsl, g_sr.dsl, g_sr.dsl, g_sr.dsl
            };
            VkDescriptorSetAllocateInfo allocate = {
                VK_STRUCTURE_TYPE_DESCRIPTOR_SET_ALLOCATE_INFO, NULL, g_sr.pool, 8, layouts
            };
            result = vkAllocateDescriptorSets(V.dev, &allocate, g_sr.set);
        }
        if (result) {
            g_sr_dead = 1;
            VKRED_ONCE(113, "FSR 1: descriptor resources unavailable (%d); using native blit", result);
            return 0;
        }
    }

    if (g_sr.pfmt != g_sfmt) {
        if (g_sr.pipe) {
            vkDestroyPipeline(V.dev, g_sr.pipe, NULL);
            g_sr.pipe = VK_NULL_HANDLE;
        }
        VkShaderModule vertex = VK_NULL_HANDLE, fragment = VK_NULL_HANDLE;
        VkShaderModuleCreateInfo vertex_info = {
            VK_STRUCTURE_TYPE_SHADER_MODULE_CREATE_INFO, NULL, 0,
            sizeof sr_vert_spv, sr_vert_spv
        };
        VkShaderModuleCreateInfo fragment_info = {
            VK_STRUCTURE_TYPE_SHADER_MODULE_CREATE_INFO, NULL, 0,
            sizeof sr_frag_spv, sr_frag_spv
        };
        VkResult result = vkCreateShaderModule(V.dev, &vertex_info, NULL, &vertex);
        if (!result) result = vkCreateShaderModule(V.dev, &fragment_info, NULL, &fragment);
        VkPipelineShaderStageCreateInfo stages[2] = {
            {VK_STRUCTURE_TYPE_PIPELINE_SHADER_STAGE_CREATE_INFO, NULL, 0, VK_SHADER_STAGE_VERTEX_BIT, vertex, "main", NULL},
            {VK_STRUCTURE_TYPE_PIPELINE_SHADER_STAGE_CREATE_INFO, NULL, 0, VK_SHADER_STAGE_FRAGMENT_BIT, fragment, "main", NULL}
        };
        VkPipelineVertexInputStateCreateInfo vertex_input = {
            VK_STRUCTURE_TYPE_PIPELINE_VERTEX_INPUT_STATE_CREATE_INFO
        };
        VkPipelineInputAssemblyStateCreateInfo assembly = {
            VK_STRUCTURE_TYPE_PIPELINE_INPUT_ASSEMBLY_STATE_CREATE_INFO, NULL, 0,
            VK_PRIMITIVE_TOPOLOGY_TRIANGLE_LIST, 0
        };
        VkPipelineViewportStateCreateInfo viewport = {
            VK_STRUCTURE_TYPE_PIPELINE_VIEWPORT_STATE_CREATE_INFO, NULL, 0, 1, NULL, 1, NULL
        };
        VkPipelineRasterizationStateCreateInfo raster = {
            VK_STRUCTURE_TYPE_PIPELINE_RASTERIZATION_STATE_CREATE_INFO, NULL, 0, 0, 0,
            VK_POLYGON_MODE_FILL, VK_CULL_MODE_NONE, VK_FRONT_FACE_COUNTER_CLOCKWISE,
            0, 0, 0, 0, 1
        };
        VkPipelineMultisampleStateCreateInfo multisample = {
            VK_STRUCTURE_TYPE_PIPELINE_MULTISAMPLE_STATE_CREATE_INFO, NULL, 0, VK_SAMPLE_COUNT_1_BIT
        };
        VkPipelineColorBlendAttachmentState blend_attachment = {0, 0, 0, 0, 0, 0, 0, 0xf};
        VkPipelineColorBlendStateCreateInfo blend = {
            VK_STRUCTURE_TYPE_PIPELINE_COLOR_BLEND_STATE_CREATE_INFO, NULL, 0, 0, 0, 1, &blend_attachment
        };
        VkDynamicState dynamic_states[] = {VK_DYNAMIC_STATE_VIEWPORT, VK_DYNAMIC_STATE_SCISSOR};
        VkPipelineDynamicStateCreateInfo dynamic = {
            VK_STRUCTURE_TYPE_PIPELINE_DYNAMIC_STATE_CREATE_INFO, NULL, 0, 2, dynamic_states
        };
        VkPipelineRenderingCreateInfo rendering = {
            VK_STRUCTURE_TYPE_PIPELINE_RENDERING_CREATE_INFO, NULL, 0, 1, &g_sfmt
        };
        VkGraphicsPipelineCreateInfo create = {
            VK_STRUCTURE_TYPE_GRAPHICS_PIPELINE_CREATE_INFO, &rendering, 0, 2, stages,
            &vertex_input, &assembly, NULL, &viewport, &raster, &multisample,
            NULL, &blend, &dynamic, g_sr.layout, VK_NULL_HANDLE
        };
        if (!result) result = vkCreateGraphicsPipelines(V.dev, V.pcache, 1, &create, NULL, &g_sr.pipe);
        vk_pipeline_cache_changed();
        if (vertex) vkDestroyShaderModule(V.dev, vertex, NULL);
        if (fragment) vkDestroyShaderModule(V.dev, fragment, NULL);
        if (result) {
            g_sr_dead = 1;
            g_sr.pipe = VK_NULL_HANDLE;
            VKRED_ONCE(114, "FSR 1: graphics pipeline unavailable for format %d (%d); using native blit", g_sfmt, result);
            return 0;
        }
        g_sr.pfmt = g_sfmt;
    }

    if (!im->full) {
        VkImageViewCreateInfo view_info = {
            VK_STRUCTURE_TYPE_IMAGE_VIEW_CREATE_INFO, NULL, 0, im->img,
            VK_IMAGE_VIEW_TYPE_2D, im->fmt, {0},
            {VK_IMAGE_ASPECT_COLOR_BIT, 0, im->levels, 0, 1}
        };
        if (vkCreateImageView(V.dev, &view_info, NULL, &im->full)) {
            im->full = VK_NULL_HANDLE;
            g_sr_dead = 1;
            VKRED_ONCE(115, "FSR 1: source image view unavailable; using native blit");
            return 0;
        }
    }

    VkDescriptorImageInfo image_info = {g_sr.samp, im->full, VK_IMAGE_LAYOUT_GENERAL};
    VkWriteDescriptorSet write = {
        VK_STRUCTURE_TYPE_WRITE_DESCRIPTOR_SET, NULL, g_sr.set[slot], 0, 0, 1,
        VK_DESCRIPTOR_TYPE_COMBINED_IMAGE_SAMPLER, &image_info
    };
    vkUpdateDescriptorSets(V.dev, 1, &write, 0, NULL);
    return 1;
}
"""
    new_renderer = (
        "typedef struct { float vp[4], dst[4], uv[4], flip, sharp; } sr_push;" in present
        or "NX2A_FSR1_CURRENT" in present
    )
    if new_renderer or "NX2A_FSR1_EASU" in present:
        state = "already"
    else:
        const_anchor = "static void present_window(vkimg_t *im, const int crop[4], double period, uint64_t ticket) {"
        present, state = _replace_once(present, const_anchor, pipeline + "\n" + const_anchor, "FSR Vulkan pipeline insertion")
    print(f"FSR Vulkan pipeline insertion: {state}")

    old_frame = r"""    vk_img_barrier_all(cb);   // after everything submitted before on this queue
    barrier(cb, g_simg[idx], VK_IMAGE_LAYOUT_UNDEFINED, VK_IMAGE_LAYOUT_TRANSFER_DST_OPTIMAL);
    VkClearColorValue black = {{0, 0, 0, 1}}; VkImageSubresourceRange rg = {VK_IMAGE_ASPECT_COLOR_BIT, 0, 1, 0, 1};
    vkCmdClearColorImage(cb, g_simg[idx], VK_IMAGE_LAYOUT_TRANSFER_DST_OPTIMAL, &black, 1, &rg);
    int cx = crop ? crop[0] : 0, cy = crop ? crop[1] : 0, cw = crop && crop[2] ? crop[2] : (int)im->w, ch = crop && crop[3] ? crop[3] : (int)im->h;
    double s = fmin((double)g_sext.width / cw, (double)g_sext.height / ch); int dw = (int)(cw * s), dh = (int)(ch * s), dx = ((int)g_sext.width - dw) / 2, dy = ((int)g_sext.height - dh) / 2;
    vk_pic_set((float)dx / g_sext.width, (float)dy / g_sext.height, (float)dw / g_sext.width, (float)dh / g_sext.height);
    VkImageBlit b = {{VK_IMAGE_ASPECT_COLOR_BIT, 0, 0, 1}, {{cx, cy, 0}, {cx + cw, cy + ch, 1}}, {VK_IMAGE_ASPECT_COLOR_BIT, 0, 0, 1}, {{dx, dy, 0}, {dx + dw, dy + dh, 1}}};
    if (vk_window_bottom_up()) { b.srcOffsets[0].y = cy + ch; b.srcOffsets[1].y = cy; }   // lower-left origin: the window image is stored bottom-up (gfx_vk_exec.c)
    vkCmdBlitImage(cb, im->img, VK_IMAGE_LAYOUT_GENERAL, g_simg[idx], VK_IMAGE_LAYOUT_TRANSFER_DST_OPTIMAL, 1, &b, VK_FILTER_LINEAR);
    VkImageLayout lay = VK_IMAGE_LAYOUT_TRANSFER_DST_OPTIMAL;
    int ovm = dm_overlay_visible(), menu = dm_menu_state(), fps = dm_overlay_fps();
    if ((ovm || menu >= 0 || fps) && overlay_ready(cb, k, menu) && (V.has_dynrender || ov_fb(idx))) {   // without dynamic rendering, only with the image's framebuffer
        barrier(cb, g_simg[idx], lay, VK_IMAGE_LAYOUT_COLOR_ATTACHMENT_OPTIMAL); lay = VK_IMAGE_LAYOUT_COLOR_ATTACHMENT_OPTIMAL;
        VkRenderingAttachmentInfo ca = {VK_STRUCTURE_TYPE_RENDERING_ATTACHMENT_INFO, NULL, g_sview[idx], lay, 0, NULL, VK_IMAGE_LAYOUT_UNDEFINED, VK_ATTACHMENT_LOAD_OP_LOAD, VK_ATTACHMENT_STORE_OP_STORE};
        VkRenderingInfo ri = {VK_STRUCTURE_TYPE_RENDERING_INFO, NULL, 0, {{0, 0}, g_sext}, 1, 0, 1, &ca, NULL, NULL};
        VkFramebuffer ofb = V.has_dynrender ? VK_NULL_HANDLE : ov_fb(idx);
        if (V.has_dynrender) vkCmdBeginRendering(cb, &ri);
        else { VkRenderPassBeginInfo rbi = {VK_STRUCTURE_TYPE_RENDER_PASS_BEGIN_INFO, NULL, g_ov.rp, ofb, {{0, 0}, g_sext}, 0, NULL};
               vkCmdBeginRenderPass(cb, &rbi, VK_SUBPASS_CONTENTS_INLINE); }
        vkCmdBindPipeline(cb, VK_PIPELINE_BIND_POINT_GRAPHICS, g_ov.pipe);
        vkCmdBindDescriptorSets(cb, VK_PIPELINE_BIND_POINT_GRAPHICS, g_ov.layout, 0, 1, &g_ov.set, 0, NULL);
        VkViewport vp = {0, 0, (float)g_sext.width, (float)g_sext.height, 0, 1}; VkRect2D sc = {{0, 0}, g_sext};
        vkCmdSetViewport(cb, 0, 1, &vp); vkCmdSetScissor(cb, 0, 1, &sc);
        ov_render(cb, ovm, menu, fps);
        if (V.has_dynrender) vkCmdEndRendering(cb); else vkCmdEndRenderPass(cb);
    }
"""
    new_frame = r"""    vk_img_barrier_all(cb);   // after everything submitted before on this queue
    int cx = crop ? crop[0] : 0, cy = crop ? crop[1] : 0, cw = crop && crop[2] ? crop[2] : (int)im->w, ch = crop && crop[3] ? crop[3] : (int)im->h;
    double scale = fmin((double)g_sext.width / cw, (double)g_sext.height / ch);
    int dw = (int)(cw * scale), dh = (int)(ch * scale), dx = ((int)g_sext.width - dw) / 2, dy = ((int)g_sext.height - dh) / 2;
    vk_pic_set((float)dx / g_sext.width, (float)dy / g_sext.height, (float)dw / g_sext.width, (float)dh / g_sext.height);
    int ovm = dm_overlay_visible(), menu = dm_menu_state(), fps = dm_overlay_fps();
    int sr = sr_on() && V.has_dynrender && dw > cw && dh > ch &&
             im->samples == 1 && im->layers == 1 && im->d == 1 && sr_ready(k, im);
    int ovon = sr && (ovm || menu >= 0 || fps) && overlay_ready(cb, k, menu);
    static int sr_was = -1;
    if (sr && sr_was != 1)
        VKLOG("[perf] FSR 1 EASU on: %ux%u -> %dx%d", im->w, im->h, dw, dh);
    else if (!sr && sr_was == 1)
        VKLOG("[perf] FSR 1 EASU off: native Vulkan blit");
    sr_was = sr;
    VkImageLayout lay;
    if (sr) {
        VkClearValue black = {{{0, 0, 0, 1}}};
        VkRenderingAttachmentInfo ca = {
            VK_STRUCTURE_TYPE_RENDERING_ATTACHMENT_INFO, NULL, g_sview[idx],
            VK_IMAGE_LAYOUT_COLOR_ATTACHMENT_OPTIMAL, 0, NULL, VK_IMAGE_LAYOUT_UNDEFINED,
            VK_ATTACHMENT_LOAD_OP_CLEAR, VK_ATTACHMENT_STORE_OP_STORE, black
        };
        VkRenderingInfo ri = {
            VK_STRUCTURE_TYPE_RENDERING_INFO, NULL, 0, {{0, 0}, g_sext}, 1, 0, 1, &ca, NULL, NULL
        };
        barrier(cb, g_simg[idx], VK_IMAGE_LAYOUT_UNDEFINED, VK_IMAGE_LAYOUT_COLOR_ATTACHMENT_OPTIMAL);
        vkCmdBeginRendering(cb, &ri);
        VkViewport vp = {0, 0, (float)g_sext.width, (float)g_sext.height, 0, 1};
        VkRect2D sc = {{0, 0}, g_sext};
        vkCmdSetViewport(cb, 0, 1, &vp);
        vkCmdSetScissor(cb, 0, 1, &sc);
        sr_push pc = {
            {(float)dx, (float)dy, (float)dw, (float)dh},
            {(float)dx * 2 / g_sext.width - 1, (float)dy * 2 / g_sext.height - 1,
             (float)(dx + dw) * 2 / g_sext.width - 1, (float)(dy + dh) * 2 / g_sext.height - 1},
            {(float)cx / im->w, (float)cy / im->h, (float)(cx + cw) / im->w, (float)(cy + ch) / im->h},
            vk_window_bottom_up() ? 1.0f : 0.0f, 0.0f, {0, 0}, {0}
        };
        sr_fsr1_constants(&pc, (float)cw, (float)ch, (float)im->w, (float)im->h,
                          (float)dw, (float)dh, (float)cx, (float)cy);
        vkCmdBindPipeline(cb, VK_PIPELINE_BIND_POINT_GRAPHICS, g_sr.pipe);
        vkCmdBindDescriptorSets(cb, VK_PIPELINE_BIND_POINT_GRAPHICS, g_sr.layout, 0, 1, &g_sr.set[k], 0, NULL);
        vkCmdPushConstants(cb, g_sr.layout, VK_SHADER_STAGE_VERTEX_BIT | VK_SHADER_STAGE_FRAGMENT_BIT, 0, sizeof pc, &pc);
        vkCmdDraw(cb, 6, 1, 0, 0);
        if (ovon) {
            vkCmdBindPipeline(cb, VK_PIPELINE_BIND_POINT_GRAPHICS, g_ov.pipe);
            vkCmdBindDescriptorSets(cb, VK_PIPELINE_BIND_POINT_GRAPHICS, g_ov.layout, 0, 1, &g_ov.set, 0, NULL);
            ov_render(cb, ovm, menu, fps);
        }
        vkCmdEndRendering(cb);
        lay = VK_IMAGE_LAYOUT_COLOR_ATTACHMENT_OPTIMAL;
    } else {
        barrier(cb, g_simg[idx], VK_IMAGE_LAYOUT_UNDEFINED, VK_IMAGE_LAYOUT_TRANSFER_DST_OPTIMAL);
        VkClearColorValue black = {{0, 0, 0, 1}};
        VkImageSubresourceRange rg = {VK_IMAGE_ASPECT_COLOR_BIT, 0, 1, 0, 1};
        vkCmdClearColorImage(cb, g_simg[idx], VK_IMAGE_LAYOUT_TRANSFER_DST_OPTIMAL, &black, 1, &rg);
        VkImageBlit b = {
            {VK_IMAGE_ASPECT_COLOR_BIT, 0, 0, 1}, {{cx, cy, 0}, {cx + cw, cy + ch, 1}},
            {VK_IMAGE_ASPECT_COLOR_BIT, 0, 0, 1}, {{dx, dy, 0}, {dx + dw, dy + dh, 1}}
        };
        if (vk_window_bottom_up()) { b.srcOffsets[0].y = cy + ch; b.srcOffsets[1].y = cy; }
        vkCmdBlitImage(cb, im->img, VK_IMAGE_LAYOUT_GENERAL, g_simg[idx], VK_IMAGE_LAYOUT_TRANSFER_DST_OPTIMAL, 1, &b, VK_FILTER_LINEAR);
        lay = VK_IMAGE_LAYOUT_TRANSFER_DST_OPTIMAL;
        if ((ovm || menu >= 0 || fps) && overlay_ready(cb, k, menu) && (V.has_dynrender || ov_fb(idx))) {
            barrier(cb, g_simg[idx], lay, VK_IMAGE_LAYOUT_COLOR_ATTACHMENT_OPTIMAL);
            lay = VK_IMAGE_LAYOUT_COLOR_ATTACHMENT_OPTIMAL;
            VkRenderingAttachmentInfo overlay_attachment = {
                VK_STRUCTURE_TYPE_RENDERING_ATTACHMENT_INFO, NULL, g_sview[idx], lay, 0, NULL,
                VK_IMAGE_LAYOUT_UNDEFINED, VK_ATTACHMENT_LOAD_OP_LOAD, VK_ATTACHMENT_STORE_OP_STORE
            };
            VkRenderingInfo overlay_rendering = {
                VK_STRUCTURE_TYPE_RENDERING_INFO, NULL, 0, {{0, 0}, g_sext}, 1, 0, 1,
                &overlay_attachment, NULL, NULL
            };
            VkFramebuffer framebuffer = V.has_dynrender ? VK_NULL_HANDLE : ov_fb(idx);
            if (V.has_dynrender) vkCmdBeginRendering(cb, &overlay_rendering);
            else {
                VkRenderPassBeginInfo begin = {
                    VK_STRUCTURE_TYPE_RENDER_PASS_BEGIN_INFO, NULL, g_ov.rp, framebuffer,
                    {{0, 0}, g_sext}, 0, NULL
                };
                vkCmdBeginRenderPass(cb, &begin, VK_SUBPASS_CONTENTS_INLINE);
            }
            vkCmdBindPipeline(cb, VK_PIPELINE_BIND_POINT_GRAPHICS, g_ov.pipe);
            vkCmdBindDescriptorSets(cb, VK_PIPELINE_BIND_POINT_GRAPHICS, g_ov.layout, 0, 1, &g_ov.set, 0, NULL);
            VkViewport overlay_viewport = {0, 0, (float)g_sext.width, (float)g_sext.height, 0, 1};
            VkRect2D overlay_scissor = {{0, 0}, g_sext};
            vkCmdSetViewport(cb, 0, 1, &overlay_viewport);
            vkCmdSetScissor(cb, 0, 1, &overlay_scissor);
            ov_render(cb, ovm, menu, fps);
            if (V.has_dynrender) vkCmdEndRendering(cb);
            else vkCmdEndRenderPass(cb);
        }
    }
"""
    if new_renderer:
        sr_struct = """typedef struct { float vp[4], dst[4], uv[4], flip, sharp; } sr_push;"""
        sr_struct_new = """typedef struct { float vp[4], dst[4], uv[4], flip, sharp; uint32_t pad[2], con[16]; } sr_push;   // NX2A_FSR1_EASU NX2A_FSR1_CURRENT
static uint32_t sr_fsr1_bits(float value) { union { float f; uint32_t u; } bits; bits.f = value; return bits.u; }
static void sr_fsr1_constants(sr_push *p, float viewport_w, float viewport_h, float image_w, float image_h,
                              float output_w, float output_h, float offset_x, float offset_y) {
    float sx = viewport_w / output_w, sy = viewport_h / output_h;
    p->con[0] = sr_fsr1_bits(sx); p->con[1] = sr_fsr1_bits(sy);
    p->con[2] = sr_fsr1_bits(0.5f * sx - 0.5f + offset_x);
    p->con[3] = sr_fsr1_bits(0.5f * sy - 0.5f + offset_y);
    p->con[4] = sr_fsr1_bits(1.0f / image_w); p->con[5] = sr_fsr1_bits(1.0f / image_h);
    p->con[6] = sr_fsr1_bits(1.0f / image_w); p->con[7] = sr_fsr1_bits(-1.0f / image_h);
    p->con[8] = sr_fsr1_bits(-1.0f / image_w); p->con[9] = sr_fsr1_bits(2.0f / image_h);
    p->con[10] = sr_fsr1_bits(1.0f / image_w); p->con[11] = sr_fsr1_bits(2.0f / image_h);
    p->con[12] = 0; p->con[13] = sr_fsr1_bits(4.0f / image_h); p->con[14] = p->con[15] = 0;
}"""
        present, state = _replace_once(present, sr_struct, sr_struct_new, "FSR push constants", "NX2A_FSR1_EASU")
        print(f"FSR push constants: {state}")
        old_pc = """sr_push pc = {{1.0f / im->w, 1.0f / im->h, (float)im->w, (float)im->h},
                      {(float)dx * 2 / g_sext.width - 1, (float)dy * 2 / g_sext.height - 1, (float)(dx + dw) * 2 / g_sext.width - 1, (float)(dy + dh) * 2 / g_sext.height - 1},
                      {(float)cx / im->w, (float)cy / im->h, (float)(cx + cw) / im->w, (float)(cy + ch) / im->h},
                      vk_window_bottom_up() ? 1.0f : 0.0f, (float)sh / 100.0f};"""
        new_pc = """sr_push pc = {{(float)dx, (float)dy, (float)dw, (float)dh},
                      {(float)dx * 2 / g_sext.width - 1, (float)dy * 2 / g_sext.height - 1, (float)(dx + dw) * 2 / g_sext.width - 1, (float)(dy + dh) * 2 / g_sext.height - 1},
                      {(float)cx / im->w, (float)cy / im->h, (float)(cx + cw) / im->w, (float)(cy + ch) / im->h},
                      vk_window_bottom_up() ? 1.0f : 0.0f, (float)sh / 100.0f, {0, 0}, {0}};
        sr_fsr1_constants(&pc, (float)cw, (float)ch, (float)im->w, (float)im->h,
                          (float)dw, (float)dh, (float)cx, (float)cy);"""
        present, state = _replace_once(present, old_pc, new_pc, "FSR EASU constants", "sr_fsr1_constants(&pc")
        print(f"FSR EASU constants: {state}")
        present = present.replace("SGSR 1.0", "FSR 1 EASU")
        print("FSR renderer integration: adapted to the existing upstream super-resolution pipeline")
    else:
        present, state = _replace_once(present, old_frame, new_frame, "FSR presentation branch", "FSR 1 EASU on:")
        print(f"FSR presentation branch: {state}")
        present, state = _replace_once(
            present,
            "VkPipelineStageFlags ws = VK_PIPELINE_STAGE_TRANSFER_BIT;",
            "VkPipelineStageFlags ws = VK_PIPELINE_STAGE_TRANSFER_BIT | VK_PIPELINE_STAGE_COLOR_ATTACHMENT_OUTPUT_BIT;",
            "FSR acquire wait stage", "VK_PIPELINE_STAGE_TRANSFER_BIT | VK_PIPELINE_STAGE_COLOR_ATTACHMENT_OUTPUT_BIT",
        )
        print(f"FSR acquire wait stage: {state}")

    front_path = repo / "nxnative/dm/android/front_android.c"
    if front_path.is_file():
        front = front_path.read_text(encoding="utf-8")
        if "static _Atomic int g_set_sr;" in front or "NX2A_FSR1_DEFAULT" in front:
            front, state = _replace_once(
                front,
                "static _Atomic int g_set_sr;",
                "static _Atomic int g_set_sr = 1;   // NX2A_FSR1_DEFAULT: enabled until the player turns it off",
                "FSR default preference",
                "NX2A_FSR1_DEFAULT",
            )
            print(f"FSR default preference: {state}")
            front_path.write_text(front, encoding="utf-8", newline="\n")
        else:
            print("FSR default preference: legacy renderer uses automatic EASU by default")

    present_path.write_text(present, encoding="utf-8", newline="\n")
    print("FSR 1 EASU integration: ready (native blit fallback retained)")
