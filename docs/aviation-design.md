# 周期变距（定稿 v4）：设计与实现映射 / Cyclic Pitch (final v4): Design and Implementation Map

> 日期 / Date：2026-12-07
> 状态 / Status：📝 定稿 v4 转写 + 实现映射（施工中；缺口见 §9）
> 仓 / Repo：`csc-aviation`（CSC: Aviation）
> 基线 / Base：CSC `main` @ `3a7f7d69`（ApiVersion 0.1.0）；Create `6.0.10+mc1.21.1`；Sable `1.2.2`

本文把用户 2026-12-07 的口述定稿（v4）原文落成仓库文档，随后按机制补上实现映射。
用户原文是唯一需求权威；实现映射与缺口分析是本文新增内容。

---

## 1. 定位 / Positioning

《机械动力：蓝图计算机 — 航空》（Create: Schematic Compute – Aviation）：
CSC 的航空附属模组。核心设备是**周期变距旋翼**——每个 Sable 物理叶片底座是独立结构，
攻角按每个底座独立值实时下发，由 CSC 节点图驱动。

## 2. 用户在案的八条（原文）/ The eight rulings (verbatim)

### 全局约束

- 每个 Sable 物理叶片底座是独立结构，玩家可在其上放置结构，彼此不构成整体。
- 攻角按每个底座独立值实时下发（④）。
- 结构数据统一存 NBT；组装 / 收起按底座粒度写入与还原。
- 控件统一口径：未接入 = 手动可调；接入 = 控件只读、显示反馈值。A 原句「不做手动控制」
  与此等价。

### ①「内置变速」

只吃 Create 的应力。输入侧：应力消耗不随输入转速改变；输出侧：输出转速随节点调节，
应力消耗按「应力–输出转速曲线」随输出转速改变。

### ②「成品叶片 / Create 实体组装」

两种形态：成品叶片 = 普通模型；Create（机械动力）实体组装 = Create 生物实体。

侧栏「方块设置」中设置 Sable 物理叶片底座数量。

图形化方式选择叶片，选中后可调整位置或删除。

带放置结构的叶片不能删除；收回 / 清空其上结构后即可删除。

### ③「物理叶片底座的组装 / 收起」

侧栏含组装、收起按键。放置方块时默认收起；点组装才放出底座，若已有 Sable 物理结构
数据则还原该结构；点收起则将底座及其搭载结构数据存入 NBT。

### ④「周期变距核心」

Sable 物理叶片底座的攻角随节点数据实时调整，每个底座取独立值。

### ⑤「Create 蓝图大印」

Sable 物理叶片上搭载的结构若加入打印需求清单，可防止刷物品。

### ⑥「方块破坏结算路径」

方块状态直接破坏扳手收起无结构数据无 NBT 物品带 NBT 物品含叶片结构数据带 NBT 物品带 NBT 物品

设计行为：预防丢失叶片结构中的方块。

### ⑦「方块模型」

简易占位模型；底部输入 Create 动力 = 真实传动接口；顶部指示方向；其余面为贴图环绕。

### ⑧「周期变距节点」

- **A 周期变距俯仰部分**：输入 x、y（-1~1），s（0~90）；s 为周期变距部分最大倾角控制；
  含最大倾角控制、手动 x-y 二维面板、手动滑块控制；接入时转为控制反馈，不做手动控制
  （即统一口径）。
- **B 基础攻角控制部分**：输入 a（-90~90），控制叶片基础攻角；控件为手动控制滑块；
  接入时转为只读反馈。
- **C RPM 油门部分**：双输入模式，编辑区切换；控件为手动滑块；接入时转为只读反馈。
  RPM（-512~512）、油门（-1~1）。
- **D 旋转方向控制部分**：位于节点编辑区 —— 可设置默认旋转方向，✓ 标记的为默认旋转方向；
  同在编辑区提供「正油门 / RPM」切换，即 C 的双输入模式入口。

---

## 3. 术语 / Terms

| 术语 | 含义 |
|---|---|
| 旋翼核心 / hub | ⑦ 的方块：Create 动力入口（底部）+ 内置变速（①）+ 图宿主 + 叶片底座管理器 |
| 叶片底座 / blade base | Sable 子级（独立结构）；玩家可在其上放置结构；攻角按底座独立下发 |
| 成品叶片 / prefab blade | 普通模型形态的叶片（无玩家结构） |
| 实体组装 / assembled blade | 玩家在底座上搭建的结构（Create/Sable 实体组装形态） |
| 收起 / retract | 底座及其搭载结构数据存入 NBT、从世界移除底座 |
| 组装 / assemble | 放出底座；已有结构数据则还原 |
| 接入 / connected | 节点输入引脚由图中连线驱动；控件转只读反馈 |

## 4. 方块层 / Block layer

### 4.1 模型与接口（⑦）

- 简易占位模型；**底部** = Create 真实传动接口（`hasShaftTowards(DOWN)`）；
- **顶部** = 方向指示；
- 其余面 = 贴图环绕。

### 4.2 内置变速（①）

- 输入侧应力消耗不随输入转速改变（常量）；
- 输出转速（顶面输出）由节点数据调节；
- 应力消耗按「应力–输出转速曲线」随输出转速改变。

### 4.3 破坏结算（⑥）

| 路径 | 结构数据 | 掉落 |
|---|---|---|
| 直接破坏（镐/爆炸等） | 无结构数据 | 无 NBT 物品 |
| 扳手收起 | 有结构数据 | 带 NBT 物品（含叶片结构数据） |
| 方块状态直接破坏（有待展开） | 有结构数据 | 带 NBT 物品（含结构数据） |

设计行为：预防丢失叶片结构中的方块。碰撞/爆炸等非玩家路径不得让结构数据凭空消失。

### 4.4 侧栏「方块设置」/ Sidebar block settings

- 底座数量；
- 组装 / 收起按键；
- 图形化选叶：选中后可调整位置或删除；带结构的叶片不能删除（收回/清空后可删）。

## 5. 节点层 / Node layer（⑧）

单一自定义节点（暂定 id `csc_aviation:cyclic_pitch`）承载 A–D 四部分：

| 部分 | 输入引脚 | 手动控件 | 接入语义 |
|---|---|---|---|
| A 周期变距俯仰 | x, y ∈ [-1,1]；s ∈ [0,90] | 最大倾角控制 + 手动 x-y 二维面板 + 手动滑块 | 只读反馈 |
| B 基础攻角 | a ∈ [-90,90] | 滑块 | 只读反馈 |
| C RPM/油门 | rpm ∈ [-512,512] 或 throttle ∈ [-1,1] | 滑块 + 模式切换 | 只读反馈 |
| D 旋转方向 | —（编辑区勾选/单选） | ✓ 标默认方向；「正油门 / RPM」切换 | — |

「接入」判定 = 对应输入引脚有连线（见 §9 缺口 G1）。

## 6. 物理层 / Physics layer

- 每个底座 = 独立 Sable 子级；攻角逐底座、逐物理子步下发；
- 组装/收起按底座粒度写读 NBT；
- 节点输出 → 旋翼核心 → 各底座攻角（含周期变距的方位角相位）。

## 7. 蓝图大印（⑤）

底座上搭载的结构要进入蓝图大印的打印需求清单，防止「打印一次、复制结构方块」。

## 8. 施工映射 / Implementation map

### 8.1 主仓 API 扩展（branch `csc-aviation-api`，API 仍 0.1.0）

| 面 | 落点 |
|---|---|
| 滑块 | `CustomWidget.Kind.SLIDER`（`min`/`max`/`step` + `pin`）；`EditWidgetGeometry` 单源；拖拽 80ms 节流、松手补齐 |
| 二维面板 | `api.CustomPad`（双轴、`PAD_ROWS=4`）+ `CustomNodeUi.pads`；x 右增、y 上增 |
| 接入只读 | `CustomNodeContext.inputConnected(pin)`（默认 false）；客户端由「上游输出 + 活图连线」解析反馈，不发 op |
| 字段行收编 | `CustomParam.fieldRow`（默认 true；false 须被 widget/pad 呈现且为 NUMBER） |
| 画笔上下文 | `CustomNodePaintContext.input(pin)` / `inputConnected(pin)` |

锚：`WidgetKitExtensionTest`、`WidgetKitGeometryTest`；主仓测试全绿。

### 8.2 附属（`csc-aviation`，0.1.0）

| 类 | 职责 |
|---|---|
| `block.CyclicRotorBlock` | 旋翼核心方块：竖直 Create 轴（底入顶出）、右键开图 |
| `block.CyclicRotorBlockEntity` | 内置变速（`SplitShaftBlockEntity.getRotationSpeedModifier`）、应力曲线（`calculateStressApplied` + `updateStressFor`）、CSC 图宿主、底座管理器宿主 |
| `node.CyclicPitchNodes` | 周期变距节点 schema（1 pad + 4 滑块 + 1 循环 + 1 开关）与求值（提供方直连写核心） |
| `rotor.RotorControl` / `CyclicPitchMath` | 控制量钳制与逐叶片攻角纯函数（headless 测试） |
| `rotor.BladeBase` / `RotorBaseManager` | 逐底座 NBT、Sable 子级组装/收起、`StructureTemplate` 跨 plot 快照、运动学姿态 |
| `rotor.RotorPhysics` | `ForgeSablePrePhysicsTickEvent` 派发（按维度过滤） |
| `network.RotorActionPacket` | 侧栏操作包（数量/组装/收起/移动/删除；64 格距离门） |
| `client.AviationClient` | 「旋翼核心」方块设置页（CSC 侧栏 API） |
| 破坏结算 | 空战利品表 + `playerDestroy` / `wasExploded` / 扳手三路掉带 NBT 物品 |
| 蓝图大印 | `writeSafe` 带结构与图；`getRequiredItems` 并入底座结构消耗（活底座重算） |

## 9. 缺口与裁决 / Gaps and rulings

- **G1 接入判定（已解）**：主仓 `CustomNodeContext.inputConnected(pin)` 落地；服务端读引脚
  还是手动参数由提供方分流，客户端控件转只读反馈。
- **G2 编辑区控件（已解）**：`SLIDER` + `CustomPad` + `fieldRow` 落地（API 仍 0.1.0）。
- **G3 叶片二形态（已裁决）**：用户 2026-12-07 澄清为「**非成品叶片 / Create 实体组装**」，
  叶片底座是 Sable 物理结构。本库按「底座 = 独立 Sable 子级；成品叶片 = 预置结构；非成品
  叶片 = 玩家在底座上搭建的方块结构」实现。
- **G4 破坏结算（已裁决）**：任何路径都保结构——只要底座有结构数据，直接破坏/扳手收起都
  掉带 NBT 物品（预防丢失）。待实现。
- **Sable 版本**：桌面源码 2.0.3，主仓/本仓 `libs` 为 1.2.2（力加载票据仅 2.x 有）。本批按
  1.2.2 编译；底座在玩家远离时可能被卸载，票据接入留待 Sable 升版（登记待办）。
- **运动学姿态**：底座不参与自由体求解，每子步 `teleport` + 清速度；物理升力/阻力
  （`BlockSubLevelLiftProvider`）不在 v4 范围，留作后续。
- **结构快照**：用 `StructureTemplate` 跨 plot 捕获/放置（Sable 自己的 Create 蓝图兼容同路），
  避免 `ServerLevelPlot.load` 的块实体绝对坐标问题；超过 64 格的单轴结构拒绝快照而非截断。
