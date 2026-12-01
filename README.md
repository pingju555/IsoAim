# IsoAim — 等距战术视角

Minecraft 1.21.1 / NeoForge 的**等距正交视角（isometric / orthographic view）+ 瞄准适配**客户端 mod。
把第一人称透视相机切换为正交投影，并用自由光标完成拾取、交互转向、准星绘制与弹道预瞄
（原版箭 / 弩箭、TACZ 枪械）。

> **命名说明**：项目早期叫 BetterMap，后来地图模块停用（世界地图 / LOD 交给 Diorama），
> 功能重心变成「等距视角 + 瞄准」，因此更名为 **IsoAim**。内部 Mod ID、配置目录、
> jar 文件名仍沿用 `bettermap_view` / `bettermap-view`，这是为了让已验证产物和玩家现有配置
> 继续可用；它们是历史遗留标识，不表示本项目还提供地图功能。

- Mod ID：`bettermap_view`（历史标识）
- 版本：`0.1.0`
- 目标：Minecraft **1.21.1**、NeoForge **`[21.1.265, 21.2)`**、Java **21**
- 侧别：CLIENT
- 许可：[GPL-3.0-only](LICENSE)；借鉴来源见 [NOTICE.md](NOTICE.md)

> 本项目是独立实现，不是 IsometricProjection / diorama / voxy-map 的分支。

---

## 功能

| 类别 | 说明 |
|---|---|
| 正交投影 | 平滑切换透视 / 正交；预设视角（yaw / pitch / span / standoff），可在 `config/bettermap-view/presets.json` 增删 |
| 自由光标 | 正交下显示系统光标用于拾取；按住旋转键才捕获鼠标转视角 |
| 交互转向 | 放置方块、攻击实体、挖掘、使用物品时人物朝向光标目标；不随相机朝向走 |
| 弹道预瞄 | 原版箭 / 弩箭、TACZ 枪械按下坠与目标距离解算上仰角 |
| 准星适配 | 正交下接管准星绘制；与 Dynamic Crosshair / TACZ 准星分工，按缩放比例缩小 |
| 头顶剔除 | 可调层数，俯视时剖掉玩家上方遮挡方块 |
| 飞行操控 | 光标 / WASD 两套模式切换 |
| 渲染兼容 | 针对 Sodium、Flywheel（Create）、Iris 的渲染路径做定向适配 |

### 默认键位

| 键 | 功能 |
|---|---|
| `O` | 切换正交视角 |
| `[` / `]` | 上一个 / 下一个视角预设 |
| `左 Alt`（按住 + 移动鼠标） | 旋转视角 |
| `=` / `-` | 放大 / 缩小（视野跨度 8–128 格） |
| `V` | 切换飞行操控（光标 / WASD） |
| `,` / `.` | 减少 / 增加头顶剔除层数 |

---

## 安装

1. 安装 NeoForge 21.1.265+（MC 1.21.1）。
2. 把 `build/libs/bettermap-view-0.1.0+1.21.1-neoforge.jar` 放进 `mods/`。
3. 启动游戏，在「选项 → 控制 → BetterMap View / BetterMap 视角」查看 / 改绑键位
   （键位分类沿用历史标识，未随项目更名改动）。

**只需这一个 jar**：API 契约类已编译进 view jar（源码级并入，非嵌套 jar），不再单独发布 `bettermap-api`。

### 已验证兼容的 mod

见 [docs/兼容Mod列表.md](docs/兼容Mod列表.md)。含 Sodium / Iris / Flywheel / Voxy / TACZ / Dynamic Crosshair / Diorama 等，以及版本冲突与规避项。光影包使用者另看配套仓库 `IsoAim-PhotonOrtho` 的 README。

---

## 仓库结构

```
IsoAim/
├── README.md                 本文件
├── LICENSE / NOTICE.md       许可证与借鉴来源
├── build/                    构建产物（1.21.1 NeoForge jar）
│   └── libs/
├── docs/                     兼容清单、测试项、接口契约
└── src/                      源码与 Gradle 构建脚本
    ├── api-src/              API 契约源码（已编进 view jar，独立保留便于维护）
    ├── view-src/             实际发布模块
    ├── map-src/              已停用的地图模块（保留存档，不参与构建产物）
    ├── settings.gradle       Gradle 工程定义
    ├── build.gradle          根构建脚本
    ├── gradle.properties     版本 / 依赖坐标
    └── mirror-init.gradle    国内镜像重写 init 脚本（见下）
```

### 架构沿革

| 阶段 | 设计 | 结果 |
|---|---|---|
| 最初 | `api` 作为前置库，`view` 与 `map` 各自依赖它 → 计划产出 **3 个 jar** | 设计留在 `docs/IsoAim-接口契约草案.md` |
| 开发中 | `map`（世界扫描 / 小地图 / LOD）实现难度过大，停止开发；地图职责交给 Diorama | 只剩 `view` + `api` |
| 最终 | 把 `api` 并入 `view`，**只产出 1 个 jar**，便于后续开发与维护 | 即当前发布形态 |

**并入方式（技术细节）**：`view/build.gradle` 用
`sourceSets.main.java.srcDir file('../api/src/main/java')` 把 api 源码直接编进 view。
产物里 `com/bettermap/api/**.class` 平铺在 jar 根目录，**不是 jar-in-jar**——
jar 内没有 `META-INF/jars/*.jar` 之类的嵌套包。这样全局只有一个 jar 导出
`com.bettermap.api.*`，避免 JPMS 重复包冲突；同时 api 源码仍独立保存在 `src/api-src/`，
后续维护继续按模块组织。

| 模块 | 状态 | 说明 |
|---|---|---|
| `view` | **唯一发布产物** | 正交相机、输入、准星、弹道、渲染兼容 |
| `api` | 源码级并入 view | 契约类已编进 view jar；源码独立保留，不再单独产出 jar |
| `map` | **停用** | 实现难度过大而未继续；世界地图 / LOD 由 Diorama 承担，源码仅作存档 |

---

## 构建

源码用 Architectury Loom，Java 21。

```bat
cd src
gradlew.bat :view:build --offline
```

产物：`src/view/build/libs/bettermap-view-0.1.0+1.21.1-neoforge.jar`

**离线构建前提**：本机需预置 NeoForge / Loom 依赖缓存。仓库 `src/local-repo/` 未随发布提供（含第三方 jar，体积大且有再分发许可问题）；`mirror-init.gradle` 把不可达的官仓地址重写到 BMCLAPI 镜像，供联网构建参考。`gradlew.bat` 通过 `-I mirror-init.gradle` 自动应用。

构建产物 SHA1（本仓库附带）：

```
6b3aba78c47f41ac83efe96024b0a49123c16811
```

---

## 已知限制

- **仅客户端**：不提供服务端的地图同步或数据共享。
- **光影包需适配**：Iris 会把正交矩阵正确送入 `gbufferProjection`，但多数光影包的深度线性化 / 雾 / AO 假设透视相机。Photon 的适配方案见配套仓库 `IsoAim-PhotonOrtho`。
- **sodium-extra 的 `panini_projection` 不要开**：它会在 `renderLevel` AFTER 阶段改鱼眼投影，与正交矩阵冲突。
- **不与 IsometricProjection 同装**：两者都改投影路径，会冲突。

---

## 相关文档

- `docs/兼容Mod列表.md` — 实测兼容 / 冲突 / 版本约束
- `docs/IsoAim-测试项.md` — 里程碑实机测试清单（开发期文档，保留当时的构建路径与哈希）
- `docs/IsoAim-接口契约草案.md` — api / view / map 契约草案（含已停用模块，仅供理解历史设计）
- 配套仓库 `IsoAim-PhotonOrtho` — Photon 光影包正交兼容的修改与版本迭代（v1→v6）
