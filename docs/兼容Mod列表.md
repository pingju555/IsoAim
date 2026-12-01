# IsoAim — 兼容 Mod 列表（原 BetterMap View）

> 命名说明：本文写于项目更名前，文中「BetterMap」均指现 **IsoAim**；`bettermap_view` 等 modid / 路径为历史标识，未改动。

> 测试实例：`1.21.1-Slate`（MC 1.21.1 / NeoForge 21.1.267+，满足 `[21.1.265,21.2)`）
> 记录时间：2026-11-27 ~ 12-01。状态分「已实测」「静态适配」「冲突/规避」。
> 结论口径：以 `logs/latest.log` 的 `Found mod file`、`Mixin ... into` 与实际画面为准，不靠静态排序推断。

---

## 已实测兼容

| Mod | 版本 | 关系 | 实测结论 |
|---|---|---|---|
| **Sodium** | 0.8.13 | 渲染管线 | 面剔除、头顶切平面、遮挡剔除均做了定向注入；缺面 / 树木破碎问题已修。见下方「Sodium 专项」 |
| **Iris** | 1.8.14-beta.1 | 光影管线 | 正交矩阵被正确送入 `gbufferProjection` 并实时求逆；光影包侧需另做适配 |
| **Flywheel**（Create 内嵌） | 随 Create | 方块实体渲染 | `FlywheelFrustumMixin` 修深度金字塔误剔除；`FlywheelVisualMixin` 强制 BE visual 可见，传送带显隐与旋转闪断已修 |
| **Create** | 6.0.10 | 机械动力 | 传送带 / 方块实体在正交下正常显示 |
| **Voxy**（neo-voxy） | 0.4.2-beta.1 | LOD 远景 | 只读访问 `AccessorPalettedContainer.getData` + 收区块更新包，不改序列化；组合投影做了正交回退 |
| **TACZ**（永恒枪械工坊：零） | 1.2.0-hotfix | 枪械 | 输入、开火方向、弹道补偿、准星全套适配；见下方「TACZ 专项」 |
| **Dynamic Crosshair** | 9.11 | 准星 | 正交下由 BetterMap 接管绘制；触及距离内 / 对应物品仍用 DCH 自身样式与颜色；缩放按 `48/span` 钳制在 0.65–1.0 |
| **Diorama** | 0.11.0 | 地图 / 缩略图 | 取代已停用的 `map` 模块；与 view 不冲突 |
| **Jade** | — | 物品提示 | 自由光标下 tooltip 正常，拾取本体未被破坏 |

### Sodium 专项

| 问题 | 处理 |
|---|---|
| `getVisibleFaces` 基于相机距离的的面剔除导致树木破碎 | `SodiumFaceCullingMixin` 注入 `DefaultChunkRenderer.getVisibleFaces(IIIIII)I`，正交下强制返回全 6 面 |
| 头顶切平面走 `LevelSlice.getBlockState(III)`，绕过原版 SectionCompiler | `SodiumLevelSliceMixin` 用字符串 target + `remap=false` + `require=0` 注入，命中切平面返回 AIR/EMPTY |
| `setupRender` 是 `@Overwrite`，`SectionOcclusionGraph.update` 注入点消失 | `LevelRendererMixin` 的 `@ModifyArg` 加 `require=0`；Sodium 自己接管遮挡剔除，无功能损失 |
| `iterateVisibleBlockEntities` 被 overwrite | 靠 `BlockEntityRenderDispatcherMixin` + `FlywheelVisualMixin` 双兜底 |

> 附带条件：`graphicsMode:0`（Fast）+ Sodium `LeavesBlockMixin.skipRendering` 会放大树叶问题，建议用 Fancy。

### TACZ 专项

| 问题 | 处理 |
|---|---|
| `InputExtraCheck.isInGame()` 要求 `isMouseGrabbed()`，正交自由光标下开火 / ADS / 换弹被吞 | `TaczInputMixin`（独立可选 mixin 配置，`required=false`）在正交受控时返回 true |
| 开火包只带时间戳，服务端读玩家自身 yaw/pitch | `TaczCompat` 用 `EventPriority.HIGH` 抢在 TACZ NORMAL 前，把玩家朝向设为光标目标并发 `ServerboundMovePlayerPacket.Rot` |
| 弹道模型与原版箭相反（先移动再阻力/重力） | `BallisticAim.compensateTacz()` 用 `updateBeforeMove` 模式；反射读 `BulletData.getSpeed/getGravity/getFriction` |
| 准星有第一人称早退，pose push/pop 包了空方法 | `TaczCrosshairMixin` 加 `@Redirect` 让 `CameraType.isFirstPerson()` 在正交受控时返回 true，再把准星与命中标记挪到光标并套缩放 |
| 准星重复绘制 | 拿枪时 `CursorStyle.render()` 直接返回，准星归 TACZ 管 |

---

## 静态适配 / 无实测

| Mod | 说明 |
|---|---|
| **Sable** 2.0.6 | 内嵌 veil 4.3.2；`clip_overwrite` 仅重定向 pick，与正交无冲突 |
| **Sodium Extra** 0.9.5 | 仅 `panini_projection=false` 时安全；开启会在 `renderLevel` AFTER 改鱼眼投影 |
| **Appraisal** | 无渲染注入，无冲突 |
| **Shaders / Photon** | Iris 矩阵正确，但光影包 GLSL 层需按适配指南改；见 `shaderpack-photon-ortho` |

### 已审计无注入冲突的 mod

Iris（`MixinTweakFarPlane` / `MixinGameRenderer` / `MixinParticleEngine`）、sable `LevelRendererMixin`、ShoulderSurfing `MouseHandlerMixin`、Dynamic Crosshair `InGameHudMixin` —— 与 BetterMap 同目标但不同方法 / 不同阶段，未观察到冲突。

---

## 冲突 / 必须规避

| 项 | 结论 | 规避 |
|---|---|---|
| **IsometricProjection** 1.0.0 | 硬冲突：都改投影路径 | 不要同装；BetterMap 为替代实现 |
| **Sodium** 0.8.14-beta.3+ | 与 sable 2.0.6 内嵌 veil 4.3.2 不兼容（sodium 要求 veil ≥4.3.3） | 锁 Sodium **0.8.13** + sodium-extra **0.9.5**；升 sodium 须先解决 sable/veil |
| **voxy-map**（独立全屏地图） | 与已停用的 BetterMap `map` 功能重叠 | Slate 未装；用 Diorama 承担地图 |
| **voxyseedgen** | 硬引用 `voxy` 类，`mods.toml` 里却声明 optional，缺本体时崩溃 | 必须先装 `neo-voxy` 本体；勿只装 SeedGen |
| **forge: 标签**（旧 NeoForge 1.20 资源包） | NeoForge 21.1 只有 `c:` 标签 | 老数据包 / 枪包配方可能做不出来，需迁移 |

---

## 依赖校验口径

装完后跑全量扫描，确认：

- `MISSING REQUIRED` = none
- `INCOMPATIBLE` = none
- 重复 modid = none

注意 `flywheel` / `ponder` 是 Create 的 jarinjar，`apollib` 是 Lithostitched 的 jarinjar —— 静态扫描会报缺，实为内嵌，不是真缺失。
