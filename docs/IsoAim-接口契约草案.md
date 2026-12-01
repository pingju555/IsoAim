# IsoAim 接口契约草案 v0.1（原 BetterMap）

> 命名说明：本文为早期设计草案，文中「BetterMap」均指现 **IsoAim**；`map` 模块已停用，现状以根目录 README 为准。
> 架构说明：本文描述的是最初「`api` 前置 + `view` / `map` 两个 jar = 3 个 jar」的方案。实际开发中 `map` 因难度过大停止，
> 随后 `api` 源码级并入 `view`，最终只产出 1 个 jar（非 jar-in-jar）。

> 状态：**草案，未实现**。依据 `.workbuddy/memory/2026-11-27.md` T02 / T03 的用户裁定。
> 范围：api / view / map 三工程的衔接契约、事件时序、降级行为；末尾附环境准备需求清单（仅列表，未执行）。

---

## 0. 工程与依赖方向

```
bettermap-api   (java-library, 无状态纯契约)
    ↑                    ↑
bettermap-view      bettermap-map
(纯客户端)           (客户端 + 服务端数据)
```

- **依赖方向单向**：view 与 map 都只依赖 api，**互不 import**。api 以 JiJ 方式随两端各自携带。
- **api 硬约束**：只放接口、record、静态数学工具、事件数据类。**禁止**放注册表对象、事件总线初始化、静态可变缓存——否则两端各嵌一份 JiJ，NeoForge 按 modid 去重后会冲突。
- **可选依赖声明**：view 对 map、map 对 view 均声明 `type="optional"`；运行时探测对方是否加载来决定是否衔接。

---

## 1. 契约 A：`ViewState`（视角状态）

包：`com.bettermap.api.view`

```java
public record ViewState(
    boolean active,              // 正交模式是否启用
    float yaw,                   // 水平旋转角（度）
    float pitch,                 // 俯仰角（度），默认 35.26439
    float span,                  // 正交视野半宽（方块数）
    double centerX, centerY, centerZ,
    ResourceKey<Level> dimension,
    float progress,              // 过渡进度 0..1
    Matrix4f projection          // 当前正交矩阵（只读副本）
) {
    public static final ViewState FALLBACK; // 固定等轴测：pitch=35.26439, yaw=45, span=48
}
```

发布方式（不用 api 自己持有监听器）：

```java
public record ViewStateChangedEvent(ViewState state) implements Event {}
```

- view mod 在状态变化时 `NeoForge.EVENT_BUS.post(...)`，map mod 订阅并**在自己内部**缓存一份。
- `FALLBACK` 是 map 单独安装时的默认值，保证契约不依赖 view 存在。

配置模型（view mod 内部，api 只定义数据结构）：

```java
public record ViewPreset(String name, float yaw, float pitch, float span,
                         float standoff, boolean builtin) {}
```

预设表内置 4 条（等轴测 35.26439°、俯视 90°、低角 20°、自定义副本）；玩家可新增/改名/删除，存 `config/bettermap-view/presets.json`。

---

## 2. 契约 B：`ProjectionMath`（投影与屏幕换算）

包：`com.bettermap.api.view`。静态工具，来源 = IsometricProjection（GPL，本项目同许可证，可借鉴代码并保留版权声明）。

```java
public final class ProjectionMath {
    public static final float DEFAULT_PITCH = 35.26439f;

    // 正交矩阵：由 view mod 在 LevelRenderer 的投影阶段调用
    public static Matrix4f orthographic(Matrix4f vanilla, float progress,
            float halfWidth, float halfHeight, float far, float standoff);

    // 屏幕 -> 世界，供地图点选 / 图标命中测试
    public static Vec3 screenToWorld(ViewState v, float screenX, float screenY,
            float viewportW, float viewportH);

    // 世界 -> 屏幕，供语义标记投影
    public static Vector3f worldToScreen(ViewState v, Vec3 world,
            float viewportW, float viewportH);

    public static int facingYaw(float yaw, float pitch);
}
```

方法原型对应：`ViewTransition.projection(...)` / `ControlMath.screenOffset` / `worldMovement` / `facingYaw`。

---

## 3. 契约 C：`VisibilityMask`（头顶剔除，半自动 + 可手调）

包：`com.bettermap.api.mask`。**算法为纯函数，状态由各端自己持有**（满足 api 无状态约束）。

```java
// 扫描结果：分类数据，两端各持一份
public record Geometry(
    int floor,                   // 投票得出的地板 Y
    LongSet structure,           // 墙/柱/栏杆等结构（按 floor+N 分层）
    LongSet overhead,            // 天花面、吊灯、悬轨（恒隐藏）
    LongSet attachments          // 招牌/旗帜/灯具（父方块隐藏则连带）
) {}

public final class MaskBuilder {
    // 半自动：扫包围盒 -> VoxelShape AABB 分类 -> 投票定 floor
    public static Geometry inspect(Level level, int[] bounds);

    // 分层判定：top = floor + clamp(retained, 0, 10)
    public static boolean hidden(Geometry g, int retained, int x, int y, int z);
}
```

各端持有的可变配置（不进 api）：

```java
int retained;                       // 0..10，默认 5，玩家可调
Set<BlockPos> forceHide;            // 手调：强制隐藏
Set<BlockPos> forceShow;            // 手调：强制保留（优先级高于 forceHide）
boolean enabled;                    // 开关
```

判定顺序：`forceShow` → `forceHide` → `MaskBuilder.hidden(...)`。

**与 WSS 原实现的差异**：WSS 的 `ShopCutawayMask` 直接 import `FurnitureCatalog` / `FurnitureMount` / `ShopFacilities`，与店铺内容系统绑死，**不可整类搬**。本项目只借鉴三个思路：VoxelShape 尺寸分类、投票定 floor、`floor+N` 分层；attachments 改为 vanilla tag/BlockState 判定（Banner / CeilingHangingSign / Chain / Lantern / Sign / TrapDoor / IronBars / Fence / Wall / EndRod），BFS 连带隐藏逻辑自己写。

**两处消费**：
- view mod：注入 `RenderChunkRegion.getBlockState/getFluidState` 返回 AIR/EMPTY；Iris 路径注入顶点着色器（`at_midBlock.w` 标记 hidden，裁剪）。默认开启，保留开关。
- map mod：在沙盘 mesh 烘焙阶段跳过 hidden 方块；UI 里可开关。

**与相机侧剖切的关系**：IsometricProjection 的 `CutawayVolume.hides(x,y,z)` 是纯几何视锥剖切，与本体积 mask 叠加（OR），不替代。

---

## 4. 契约 D：`SemanticMarker`（语义图层扩展点）

包：`com.bettermap.api.marker`。这是 map mod 对第三方开放的扩展点，view mod 不消费。

```java
public interface SemanticMarker {
    ResourceLocation type();      // waystone / ftb_waypoint / ftb_claim / create_rail /
                                  // aeronautics_vehicle / independent_waypoint / ...
    ResourceKey<Level> dimension();
    Vec3 position();
    String label();               // 可空
    void render(GuiGraphics g, ViewState v, Vector3f screenPos, float scale);
}

public interface MarkerSource {
    void collect(Consumer<SemanticMarker> sink);
}
```

内置 source 与数据源：

| 图层 | 数据源 |
|---|---|
| 指路石 | `WaystonesAPI`（diorama `Waystones` 参考） |
| FTB 路径点 / 区块 | `dev.ftb.mods.ftbchunks.client.map.MapManager` |
| 独立路径点 | 自研，存 `config/bettermap-map/waypoints.json` |
| Create 轨道 | `com.simibubi.create.compat.trainmap.TrainMapManager` / `TrainMapSync` |
| 航空学载具 | Sable 子关卡（反射软读 `SubLevelContainer` / `ClientSubLevel.renderPose`） |
| 领地 | FTB Teams（diorama `WebClaims` 参考） |

---

## 5. 事件时序

| 阶段 | view mod | map mod |
|---|---|---|
| 启动 | 注册键位、加载预设、`CameraController` 初始化 | 探测 view 是否加载；未加载则用 `ViewState.FALLBACK` |
| 每帧渲染前 | 计算 `ViewState` → post `ViewStateChangedEvent` | 订阅事件 → 更新视口 → `pumpFor3D(centerX,centerZ,radiusTiles)` 请求 LOD |
| 正交 pass | 输出正交投影矩阵 + 视锥剖切 | 在同一矩阵下渲染 mesh + markers |
| mask 重建 | 区块加载 / 方块变更 → 重算 `Geometry` | 同样重算自己的副本；`retained` 变化只重算判定，不重扫 |
| 配置变更 | 预设切换 → `retarget(animate)` | retained / 开关变更 → 局部刷新 |
| 卸载 | 无额外动作 | 释放 tile 缓存与快照 |

**关键**：`ViewStateChangedEvent` 只在状态变化时 post，不每帧无条件 post（避免 map 反复重算 LOD）。过渡动画期间按帧 post，但 map 侧对 LOD 请求做去重。

---

## 6. 降级矩阵

| 场景 | 行为 |
|---|---|
| 只装 view | 等距相机 + 世界内剔除，无地图 |
| 只装 map | 固定等轴测预设，无世界内剔除，沙盘剔除仍可用 |
| 两端都装 | 自动衔接，共享视角状态与 mask 算法 |
| 无 FTB Chunks | 独立路径点系统接管 |
| 无 Create | 隐藏轨道图层 |
| 无 Sable / Aeronautics | 隐藏载具图层 |
| 性能不足 | 启用 2×2 块压缩（`AtlasChunkIndex` 式 `x>>2` 分桶），主路径仍是完整呈现 |
| Iris / Sodium 缺席 | 走非 Iris 的 `RenderChunkRegion` 注入路径 |

---

## 7. 许可证边界

| 来源 | 许可证 | 可用方式 |
|---|---|---|
| IsometricProjection | GPL-3.0-only | 可借鉴/引用代码，本项目同样 GPL-3.0 开源，保留版权声明 |
| diorama | MIT | 可借鉴代码，保留版权声明 |
| voxy-map | MIT | 可借鉴代码，保留版权声明 |
| memory_atlas | All Rights Reserved | **仅看思路**，自行实现 |
| wonder_shop_story_core | All Rights Reserved | **仅看思路**，自行实现 |

---

## 8. 环境准备结论（2026-11-27 20:05 更新：构建系统改为 Architectury Loom）

> MDG 因 `neoform-runtime:2.0.31` 在国内所有镜像缺失而无法构建；改走 **Architectury Loom 1.13.469**（MCP 10 步流程），实测 `gradlew build` 成功。以下保留历史直链备查，但不再是构建路径。

### 已具备（已落地）
- **Java**：21.0.9 LTS ✅
- **Gradle wrapper**：9.0.0 ✅（9.2.1 缓存是空 `.part`，官方下载 SSL 失败）
- **构建系统**：Architectury Loom `1.13-SNAPSHOT`（解析为 1.13.469）✅
- **NeoForge**：21.1.265 七文件已由用户下载到 `local-repo/net/neoforged/neoforge/21.1.265/` ✅
- **构建工具包**：loader/earlydisplay 4.0.45、bus 8.0.5、mergetool 2.0.0/2.0.3、installertools 2.1.2、AutoRenamingTool 2.0.3、mcinjector 3.8.0、DiffPatch 2.0.7、modlauncher 11.0.5（后者从 `.minecraft/libraries` 取得）✅
- **CFR**：0.152 在 `_tmp/cfr/` ✅
- **九份可选依赖 jar**：已归集到 `compileOnly/` ✅
- **许可证**：`LICENSE` + `NOTICE.md` ✅

### 历史下载清单（已完成，仅备查）
当时本地 Gradle 缓存没有 21.1.265，曾需以下文件（现均已下载并校验）：

| 文件 | 直链 | 必需 |
|---|---|---|
| `neoforge-21.1.265.pom` | `https://maven.neoforged.net/releases/net/neoforged/neoforge/21.1.265/neoforge-21.1.265.pom` | ✅ |
| `neoforge-21.1.265.module` | `https://maven.neoforged.net/releases/net/neoforged/neoforge/21.1.265/neoforge-21.1.265.module` | ✅ |
| `neoforge-21.1.265-userdev.jar` | `https://maven.neoforged.net/releases/net/neoforged/neoforge/21.1.265/neoforge-21.1.265-userdev.jar` | ✅ |
| `neoforge-21.1.265-universal.jar` | `https://maven.neoforged.net/releases/net/neoforged/neoforge/21.1.265/neoforge-21.1.265-universal.jar` | ✅ |
| `neoforge-21.1.265-installer.jar` | `https://maven.neoforged.net/releases/net/neoforged/neoforge/21.1.265/neoforge-21.1.265-installer.jar` | 可选 |
| `neoforge-21.1.265-sources.jar` | `https://maven.neoforged.net/releases/net/neoforged/neoforge/21.1.265/neoforge-21.1.265-sources.jar` | 可选 |

若 21.1.265 目录 404，改下 **21.1.267**（同为 1.21.1 分支，满足 `[21.1.265,21.2)`），仅替换 URL 中的版本号。

### 版本结论（最终）
- **构建插件**：`dev.architectury.loom` `1.13-SNAPSHOT` → 1.13.469；`loom.platform=neoforge` 必须写在 `gradle.properties`。
- **Gradle**：`9.0.0`（本地 dists 完整；与 DangoMusic 已跑通的 Loom 构建一致）。
- **Minecraft / NeoForge**：`1.21.1` / `21.1.265`，走 `minecraft` + `mappings loom.officialMojangMappings()` + `neoForge(...)` 三个 Loom 配置。
- **镜像**：`mirror-init.gradle` 在 `beforeSettings` 与 `allprojects` 两处改写官方仓库 URL → BMCLAPI；插件仓库也需改写，否则 `mcinjector` / `DiffPatch` 会走官方源超时。
- **产物**：`view/build/libs/bettermap-view-0.1.0+1.21.1-neoforge.jar`（18.9 KB，10 个 class，含 4 个 api 契约类）。
- **JiJ**：里程碑 1 直接把 api 源码编进 view jar；后续改为 api 独立 jar + JiJ。

### 仓库 URL
| 用途 | URL |
|---|---|
| MDG 插件 | `https://plugins.gradle.org/m2/` |
| NeoForge（官方，国内常超时） | `https://maven.neoforged.net/releases/` |
| **NeoForge（国内镜像，实测可用）** | `https://mirrors.qlu.edu.cn/bmclapi/net/neoforged/neoforge/` ／ `https://mirrors4.qlu.edu.cn/bmclapi/net/neoforged/neoforge/` |
| Maven Central | `https://repo.maven.apache.org/maven2/` |
| Minecraft libraries | `https://libraries.minecraft.net/` |
| Forge（仅小文件） | `https://maven.minecraftforge.net/`（`curl` 需 `--ssl-no-revoke`；fatjar 会挂死） |

### 配置路径（最终决定）
- `config/bettermap-view/presets.json` — 视角预设（内置 4 条 + 玩家新增，客户端全局）
- `config/bettermap-view/settings.json` — 视角开关 / 默认预设 / 剔除 retained
- `config/bettermap-map/settings.json` — 地图侧开关 / retained / LOD 档位
- `config/bettermap-map/waypoints.json` — 自研独立路径点（客户端本地；与 FTB Chunks 数据分离）

---

## 附：原始需求清单（已处理，保留备查）

### 已具备（只读盘点确认）
- **Java**：21.0.9 LTS ✅
- **Gradle wrapper 缓存**：8.1 / 8.5 / 8.9 / 8.11 / 9.0.0 / 9.2.1（无全局 CLI，项目走 `gradlew`）
- **MDG 缓存**：`moddev-gradle`、`neoform`、`neoform-runtime`、`JarJar*` 均在 `~/.gradle/caches/`
- **CFR**：0.152 在 `_tmp/cfr/`，可继续反编译
- **验证实例候选**：`1.21.1-NeoMCV`（NF 21.1.265），满足契约最低版本

### 待确定 / 待补齐
1. **NeoForge 版本**：契约下限 `21.1.265`（IsometricProjection 要求 `[21.1.265,21.2)`）。本地 Gradle 缓存**仅有 21.1.172 / 21.1.249 / 21.1.250** → 需获取 21.1.265+ 的依赖产物；`maven.neoforged.net` 硬墙，需确认镜像源或离线 jar 方案。
2. **MDG 版本**：需锁定与 NF 21.1.265 兼容的 ModDevGradle 版本（缓存中已有 `moddev-gradle`，具体版本待查）。
3. **Gradle 版本**：需按锁定的 MDG 版本选定 wrapper 版本（缓存中 8.11 或 9.0.0 可用；需 MDG 兼容性确认）。
4. **工程骨架**：三个 Gradle 子项目 —— `api`（java-library）、`view`、`map`；根 `settings.gradle` 聚合；`api` 以 JiJ 嵌入两端。
5. **依赖源**：central / piston-data / libraries.minecraft.net 可达；`maven.minecraftforge.net` 小文件可下（`curl --ssl-no-revoke`），fatjar 会挂死 —— 构建脚本需按此配置仓库顺序。
6. **可选依赖的编译期 jar**：FTB Chunks / Library / Teams、Waystones、Create、Railways Navigator、Sable、Aeronautics —— 需确定从哪些仓库取（部分在本地实例 mods 目录可直接引用做 `compileOnly`）。
7. **许可证文件**：GPL-3.0 `LICENSE` + 借鉴 diorama/voxy/IsometricProjection 的版权声明头。
8. **配置文件约定**：`config/bettermap-view/presets.json`、`config/bettermap-map/waypoints.json`、mask 的 retained 与开关持久化位置。
9. **验证环境**：NF ≥ 21.1.265 的实例（不绑定具体存档，仅按版本准备）。
