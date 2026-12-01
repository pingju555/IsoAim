# IsoAim-PhotonOrtho — Photon 光影包正交视角兼容补丁

给 `低配photon-voxy-support` 光影包打补丁，使其在等距正交视角（配套 mod：**[IsoAim](https://github.com/pingju555/IsoAim)**）下正常渲染。
**不修改 IsoAim、Iris 或原光影包**，只在 GLSL 层识别并分支处理正交投影。

- 原包：`低配photon-voxy-support.zip`（对应 Photon / Voxy 支持版）
- 产出：`低配photon-voxy-support-正交兼容.zip`（v6）
- 补丁脚本：`patches/patch_photon.py`
- 判定：`gbufferProjection[3][3] == 1.0` → 正交；`0.0` → 透视。透视路径**原样保留**。

---

## 用法

```bat
:: 1) 编辑 patches\patch_photon.py 顶部三项路径常量
::    SRC_ZIP   = 你合法取得的原包路径
::    DST_ZIP   = 输出路径（建议直接写到实例 shaderpacks\ 下）
::    WORK_ROOT = 临时解压目录

:: 2) 运行
python patches\patch_photon.py

:: 3) 把产出的 zip 放进 <实例>\shaderpacks\，游戏内 Esc → 光影 → 选「低配photon-voxy-support-正交兼容」→ 应用
```

脚本会**从原包重新解压**再打补丁，可重复运行。覆盖 zip 后建议重启游戏并在 Iris 菜单重选一次；仅 `F3+R` 可能不刷新缓存。

---

## 改了什么

| 文件 | 修改 |
|---|---|
| `include/utility/space_conversion.glsl` | 深度线性化从「写死 near=0.05 的透视公式」换成逆投影矩阵法，正交 / 透视都精确 |
| `include/misc/lod_mod_support.glsl` | 手写组合投影在正交时退回 gbuffer 矩阵；新增 `bm_is_orthographic()` / `bm_camera_forward()` |
| `include/fog/simple_fog.glsl` | 新增 `border_fog_ortho()` helper（实际由 v4 整块跳过替代） |
| `program/d4_deferred_shading.fsh` | 地形像素视线方向改为相机前向（天空保留放射）；border fog 整块跳过；天空光下限；AO 中和 |
| `program/c0_vl.fsh` | 正交非 LOD 像素禁用体积雾（透射率=1、散射=0） |

透视路径与 Voxy LOD 分支未改动。

---

## 版本迭代（血泪史）

| 版本 | 现象 | 根因 → 处理 |
|---|---|---|
| v1 | 深度正确，但整片黄褐雾 + 放射锥形光 | 放射视线喂进大气散射，μ 在屏幕上从 -0.6 扫到 -1.0 → 视线改相机前向 |
| v2 | 黄褐雾消失，中央变纯黑矩形（外围 LOD 正常） | 朝下方向让 `horizon_color` 采到天空 LUT 黑色地面条目，浓雾把地形涂黑 |
| v3 | 黑块仍在，且更大 | 只把雾权重置 1 不够；`project_sky(纯俯视)` 里 `normalize((0,0))=NaN`，`mix(NaN, x, 1.0)` 仍是 NaN |
| v4 | 黑块消失，但下半屏发黑 | 两个独立黑源：① border fog 的 NaN（整块跳过）② 体积雾射线长约 2048 格、消光到 0（正交禁体积雾） |
| v5 | 下半屏仍黑，**画面无变化** | 误判为 lightmap 有效范围；下限设 0.92，但 `get_lightmap_shadows` 要 ≥0.9667 才返回 1 |
| v6 | 待实机确认 | 真凶是 GTAO：屏幕空间射线步长在正交巨大视锥里塌成亚像素，AO 退化成固定暗斑 → 正交地形 AO 中和 |

**通用教训**：

- GLSL 里禁用某效果必须让相关值**根本不被求值**，不能只把混合权重置 0/1 —— NaN 会穿透 `mix` / `step`。
- 正交 near 取负会让线性深度跨度达数千格；任何「用视线距离当射线长度」的写法都要 clamp 或直接禁用。
- 改参数后画面**纹丝不动**是强信号：找错路径了。先看症状的空间属性——屏幕空间固定 → AO / 后处理；世界固定 → 阴影 / lightmap。

---

## 文档

- `docs/光影包正交视角适配指南_给AI_Agent_20261130.md` — 给其他 agent 的完整适配指南（含矩阵/深度/雾/AO 各节）
- `docs/1.21.1-Slate_光影与正交视角不兼容诊断_20261130.md` — 为什么不兼容的原理诊断

---

## 许可

补丁脚本本身 GPL-3.0-only。原光影包版权归其作者所有，本仓库**不包含原包或补丁后整包**，只提供脚本与说明，请自行对合法取得的原包执行。
