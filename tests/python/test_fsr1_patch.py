import ast
import importlib.util
import tempfile
import unittest
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
PAYLOAD = ROOT / "app/src/main/assets/nx2a/payload"
PATCHER = PAYLOAD / "fsr1_patch.py"


def load_patcher():
    spec = importlib.util.spec_from_file_location("nx2a_fsr1_patch", PATCHER)
    module = importlib.util.module_from_spec(spec)
    spec.loader.exec_module(module)
    return module


class Fsr1PatchTests(unittest.TestCase):

    def test_legacy_renderer_gets_easu_pipeline_and_native_fallback(self):
        patcher = load_patcher()
        tree = ast.parse(PATCHER.read_text(encoding="utf-8"))
        old_frame_node = next(
            node for node in ast.walk(tree)
            if isinstance(node, ast.Assign)
            and any(isinstance(target, ast.Name) and target.id == "old_frame" for target in node.targets)
        )
        old_frame = ast.literal_eval(old_frame_node.value)
        with tempfile.TemporaryDirectory(prefix="nx2a-fsr1-legacy-") as temp:
            repo = Path(temp)
            android = repo / "nxnative/dm/android"
            shaders = android / "shaders"
            shaders.mkdir(parents=True)
            (android / "build.py").write_text(
                "for sh in sorted((DM / 'android/shaders').glob('*.*')):\n"
                "    subprocess.run([str(GLSLC), '--target-env=vulkan1.1', '-O', str(sh), '-o', str(spv)], check=True)\n"
            )
            (android / "gfx_vk_present.c").write_text(
                '#include "overlay_frag.spv.h"\n'
                "static void present_window(vkimg_t *im, const int crop[4], double period, uint64_t ticket) {\n"
                + old_frame
                + "\nVkPipelineStageFlags ws = VK_PIPELINE_STAGE_TRANSFER_BIT;\n}\n"
            )
            (android / "front_android.c").write_text("/* legacy renderer has no SR menu yet */\n")

            patcher.apply(repo, PAYLOAD)
            patched = (android / "gfx_vk_present.c").read_text()
            self.assertIn("static int sr_ready", patched)
            self.assertIn("sr_fsr1_constants(&pc", patched)
            self.assertIn("vkCmdDraw(cb, 6, 1, 0, 0)", patched)
            self.assertIn("vkCmdBlitImage", patched)
            self.assertIn("VK_PIPELINE_STAGE_COLOR_ATTACHMENT_OUTPUT_BIT", patched)
            self.assertIn("FSR 1 EASU on:", patched)

            patcher.apply(repo, PAYLOAD)
            self.assertEqual(patched, (android / "gfx_vk_present.c").read_text())

    def test_current_renderer_gets_easu_constants_and_default_enable(self):
        patcher = load_patcher()
        with tempfile.TemporaryDirectory(prefix="nx2a-fsr1-") as temp:
            repo = Path(temp)
            android = repo / "nxnative/dm/android"
            shaders = android / "shaders"
            shaders.mkdir(parents=True)
            (android / "build.py").write_text(
                "GL_SRC = sorted(p for p in (DM / 'android/shaders').iterdir() if p.suffix in ('.vert', '.frag', '.comp'))\n"
                "for sh in GL_SRC:\n"
                "    subprocess.run([str(GLSLC), '--target-env=vulkan1.1', '-O', str(sh), '-o', str(spv)], check=True)\n"
            )
            (android / "gfx_vk_present.c").write_text(
                '#include "overlay_frag.spv.h"\n'
                "typedef struct { float vp[4], dst[4], uv[4], flip, sharp; } sr_push;\n"
                "sr_push pc = {{1.0f / im->w, 1.0f / im->h, (float)im->w, (float)im->h},\n"
                "                      {(float)dx * 2 / g_sext.width - 1, (float)dy * 2 / g_sext.height - 1, (float)(dx + dw) * 2 / g_sext.width - 1, (float)(dy + dh) * 2 / g_sext.height - 1},\n"
                "                      {(float)cx / im->w, (float)cy / im->h, (float)(cx + cw) / im->w, (float)(cy + ch) / im->h},\n"
                "                      vk_window_bottom_up() ? 1.0f : 0.0f, (float)sh / 100.0f};\n"
                "SGSR 1.0\n"
            )
            (android / "front_android.c").write_text("static _Atomic int g_set_sr;\n")

            patcher.apply(repo, PAYLOAD)
            patched = (android / "gfx_vk_present.c").read_text()
            self.assertIn("NX2A_FSR1_EASU", patched)
            self.assertIn("sr_fsr1_constants(&pc", patched)
            self.assertIn("FSR 1 EASU", patched)
            self.assertIn("g_set_sr = 1", (android / "front_android.c").read_text())
            self.assertTrue((shaders / "ffx_a.h").is_file())
            self.assertTrue((shaders / "ffx_fsr1.h").is_file())
            self.assertTrue((shaders / "sr.vert").is_file())
            self.assertTrue((shaders / "sr.frag").is_file())

            patcher.apply(repo, PAYLOAD)
            patched_again = (android / "gfx_vk_present.c").read_text()
            self.assertEqual(patched, patched_again)


if __name__ == "__main__":
    unittest.main()
