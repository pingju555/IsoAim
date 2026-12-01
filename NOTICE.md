# NOTICE — IsoAim（原 BetterMap）

本项目整体采用 **GPL-3.0-only** 许可证，全文见 `LICENSE`。

## 借鉴来源与版权声明

以下列出实现中借鉴/参考的外部实现。GPL 与 MIT 来源保留原始版权声明；All Rights Reserved 来源**仅参考思路、独立重写**，未复制任何代码。

| 组件 | 来源 | 许可证 | 借用范围 |
|---|---|---|---|
| 正交投影 / 相机 / 视锥剖切 | IsometricProjection 1.0.0（flycats233） | GPL-3.0-only | `ViewTransition.projection`、`CameraController`、`CutawayVolume` 等算法与实现 |
| 地图数据 / 图块烘焙架构 | diorama 0.11.0 | MIT | `data` / `bake` / `render.gpu` 分层结构、`SavedChunk` / `TileStore` 思路 |
| LOD 流式与 GPU mesh | voxy-map 0.5.2 | MIT | `VoxyTileSource` / `LiveTileStore` / `Gpu3DMap` 架构 |
| 头顶分层剔除思路 | 奇妙商店物语 1.6.8（`wonder_shop_story_core`） | All Rights Reserved | 仅参考 VoxelShape 分类、投票定 floor、`floor+N` 分层；代码独立实现 |
| 2×2 块压缩思路 | Memory Atlas 0.50.0 | All Rights Reserved | 仅参考 `AtlasChunkIndex` 的分桶思路；代码独立实现 |

## 源码文件头模板

新建 Java 源文件时使用：

```java
/*
 * IsoAim — <模块名>
 * Copyright (C) 2026 IsoAim contributors
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program.  If not, see <https://www.gnu.org/licenses/>.
 *
 * SPDX-License-Identifier: GPL-3.0-only
 */
```

借鉴了 MIT 来源的单个文件，追加一行：

```java
 * Portions adapted from <项目名> (MIT License), Copyright (c) <原作者>.
```
