# 周期变距（定稿 v4）：设计与实现映射 / Cyclic Pitch (final v4): Design and Implementation Map

> 日期 / Date：2026-12-07
> 状态 / Status：✅ v4 动力、变距、收放、控制与交互已实现。两格共轴反桨与差动偏航见 §3.2 和 §4.2。客户端实测与兼容范围见 §7。
> 扩展设备：✅ 独立物理轴承和舵机模式见 §3.3，[节点用法](../README.md#物理轴承--physics-bearing)见使用说明。
> 节点教程 ✅ [周期变距和物理轴承](../README.md#节点教程--node-tutorials)均包含手调和接线演示、可跳过的练习。播放流程与 CSC 接口要求见 §3.5。
> 仓 / Repo：`csc-aviation`（CSC: Aviation）
> 配套版本 / Dependencies · [CSC 固定提交 / Pinned CSC revision](../.github/workflows/pr-test.yml)（含 `NodeTutorial.Panel`） · Create `6.0.10+mc1.21.1` · Sable `1.2.2`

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

## 3. 已确认的实现边界

沿用 v4 的单端输入。±512 RPM 指独立旋翼的转速，端盖只指示方向。后续试飞需求增加了原生帆面气动力和对机身的传力。成品叶片采用预制底座，非成品叶片由玩家在底座上搭建。

### 3.1 轴承和桨根 / Bearing and blade roots

点击地面时竖放，保留玩家朝向决定的机头。点击东、南、西、北侧面或横轴端面时，轴向沿该面向外，端盖箭头固定朝上。扳手不改变横装方向。未写入 `horizontal` 的存档默认竖放。

两种核心和共轴外壳共用 `RotorMount`。竖装时 `facing` 记录箭头，横装时记录轴向。桨盘局部 +Y 从输入端指向端盖，−Z 沿箭头，+X 指向正对端盖时的右侧。先在桨盘坐标内计算相位、桨距与轴向角速度，再按安装方向和机身姿态转入世界坐标。旋转和镜像结构时，横装箭头始终朝向机身局部上方。

仅轴向的反面接收 Create 动力。手持方块点击输入面时跳过开图交互，由 Create 通过 `hasShaftTowards` 对齐传动杆和齿轮。输入半轴和带黄铜键的压环按 Create 的 `getSpeed()` 和相位渲染，桨叶收起、停桨或差动偏航都不改变输入轴的显示转速。断电或过载时输入轴随动力网停转。

核心端盖用小号暗色箭头标记上推方向，运转时只点亮侧灯。连接臂从轴承伸入薄片，按 Sable 两端的插值姿态绘制，不增加质量或碰撞体。单旋翼的桨盘通过核心方块中心，离输入面 0.5 格。变距绕径向轴旋转，机身倾斜时整组随动。

参考航空学的[薄片形状](https://github.com/Creators-of-Aeronautics/Simulated-Project/blob/41c5b61a9f42c99812271eedd85b53d4fbcf2c5e/simulated/common/src/main/java/dev/simulated_team/simulated/index/SimBlockShapes.java#L46-L56)和[破坏联动](https://github.com/Creators-of-Aeronautics/Simulated-Project/blob/41c5b61a9f42c99812271eedd85b53d4fbcf2c5e/simulated/common/src/main/java/dev/simulated_team/simulated/content/blocks/swivel_bearing/link_block/SwivelBearingPlateBlockEntity.java#L45-L62)，将每片底座的局部 +X 定义为朝外。薄片占 12–16 像素，选取和支撑面覆盖 12.1–16 像素，碰撞截面居中且宽高各 10 像素。第一格桨叶直接接在外侧。每片地块独立，多个薄片共享同一核心。

半径从转轴量到薄片中面。薄片中面相对根方块中心向外偏 6/16 格。半径按配置总数计算，1–4 片为 15/16 格，5–8 片依次为 19/16、23/16、27/16、31/16 格。第一格桨叶中心再向外 10/16 格。单独收放不会挪动其余桨根。保留原安装角，忽略旧的手调半径。

按一格方形截面在 45° 变距时的最大半宽计算，薄片内侧与核心角点、相邻均布薄片之间均预留至少 1/16 格。内缘半径向上取整到 1/16 格，再加薄片半厚。手调安装角或自行搭建的附加载荷可能相交。缩短力臂也会降低同转速下的帆面线速度，试飞时应重新检查油门。

Each arm extends from its disk center to the interpolated position of its plate. Each plate faces outward and accepts the first blade block directly on its rim. The configured mount count sets the radius to the plate midplane. Check wider attachments and custom angles separately. Moving sails inward reduces their speed at a given RPM.

[用户操作和构建](../README.md) · [Sable 对照源码](https://github.com/ryanhcode/sable/tree/mc1.21.1-1.2.2-neoforge) · [服务端测试](../src/gametest/java/io/github/y15173334444/csc_aviation/rotor/RotorGameTests.java)

### 3.2 两格共轴反桨核心

输入端 `coaxial_rotor` 持有唯一的动力接口、图和方块实体。外端 `coaxial_rotor_top` 没有独立物品和方块实体。沿轴向向外延伸一格，放置前检查空间、区块、世界边界和玩家权限。两格须沿同一轴向配对，右键、扳手、采掘和爆炸都转交输入端处理。横装时侧栏将下层和上层分别标为输入端和外端。薄片拆卸按实际宿主选择物品。两处核心与被点击的薄片分别接受破坏保护检查。移动和回滚不触发结算。打印只从输入端收取一次材料并生成外壳。

沿轴向量取，下层桨盘离输入面 4/16 格，上层离输入面 28/16 格，间距 1.5 格。轴线居中的一格方形截面在全变距范围内最大扫高为 √2 格，交会时净距至少约 0.086 格。该保证仅覆盖一格截面的桨，增厚或偏置的载荷需自行检查。连接臂、姿态和求力共用各层轴心。

两层默认各 4 片，按每层 1–8 片共享数量和半径。第 i 片的默认安装角从 0 起计，下层为 2πi/n，上层再加 π/n。数量变化时重新均分。服务端按先下后上的顺序保存所有底座，层号由宿主类型和位置推导。批量操作复用同一份列表校验和收放。缩量或删除必须先检查上下对应位置。物品、打印和重复 UUID 检查的范围覆盖整机。

### 3.3 物理轴承和舵机模式

`physics_bearing` 可朝六个方向安装，背面接入 Create 动力。`BearingAssembly` 在正面自动生成一块 `bearing_plate`。本体保存 Sable 地块 UUID 和配对键，重载时等待原薄片恢复。拆掉任一端会解除关节并移除薄片，载荷、容器内容和运动状态留在原物理体上。如果本体已被强制移除且薄片暂未加载，`BearingReleases` 会在原地块恢复后核对配对键再处理。

`BearingJoint` 在每个物理子步测量薄片相对机身的角度和转速。转速模式向两端施加大小相等、方向相反的角冲量。舵机模式以安装姿态为零位，面向薄片顺时针为正，按限速沿最短路径移动目标角度。两种模式的力矩上限均为 16384。旋转中加装重物时，若惯量增幅超过 5%，转速控制会等待一个物理子步，让 Rapier 先应用新惯量。

供能正常时，零转速或零舵机限速会触发主动制动，在力矩上限内保持当前角度。断电、过载或控制图停止时保留关节，允许载荷自由转动。只有通电的舵机在角差不超过 1°、相对转速绝对值不超过 1 RPM 时才报告到位。

### 3.4 创造物品栏

✅ [Aviation](../src/main/java/io/github/y15173334444/csc_aviation/Aviation.java) 在构造期通过 `CreativeTabSections.register` 把三件物品按单旋翼、共轴和物理轴承的顺序登记到 CSC 页。分区为 `csc_aviation:aviation`，顺序值 100。`csc_aviation:banner` 是 12 帧的独占 GUI 横幅，每帧 162×18，悬停时每 2 tick 换帧。附属不注册创造页，薄片和共轴上层仍由本体生成。可用 Node.js 22 及以上版本运行[横幅生成脚本](../assets-src/creative_tab_banner/render-banner.mjs)重建贴图和动画元数据。

### 3.5 手调与接线教程 / Manual controls and wiring

在画布或右侧常驻节点库中悬停节点，长按 `W` 进课。点击节点标题右上角的 ▶ 或按空格推进对白，展开后自动逐项演示并高亮控件。演示可以「跳至结果」，在结果页可选「再演示」或「继续」。开场和练习邀请均可选「进入接线」。

Hover over a node on the canvas or in the sidebar library and hold `W`. Click ▶ in the title or press `Space` to advance. The demo opens the controls and highlights each one in turn. **Skip** jumps to the result, where **Replay** and **Next** are available. Choose **Wiring** at the start or at the invitation to go straight to wiring.

「我来试试」从折叠的默认节点开始。玩家先点 ▶，再操作当前高亮的控件。松手时按目标值和容差判定，达标后保留当前值并切换到下一项。中途可选「跳过练习」。接线阶段使用新的示例图，手调值恢复默认。课程只显示示例指令，不读取玩家设备的实测值，也不发送设备控制指令。

**Try it** starts with a collapsed node at its defaults. Click ▶ and use the highlighted control. Releasing the mouse checks the value against the goal’s tolerance. Each completed step keeps its setting for the next step. **Skip practice** is available throughout. Wiring starts on a fresh example graph at default settings. The lesson displays example commands without reading or controlling the player’s device.

| 课程 / Lesson | 演示 / Demonstration | 手调目标 / Practice goals |
| --- | --- | --- |
| 周期变距 / Cyclic Pitch | 单旋翼和共轴共用。演示驱动方式、转向、转速、油门、基础桨距、变距幅度和摇杆两轴。演示自动滚到两项共轴差动。实际编辑时可拖动右侧滚动条。 / Both hubs share the drive, direction, speed, throttle, pitch, range and stick demo. The demo scrolls to the two coaxial yaw controls automatically. In the editor, drag the scrollbar on the right. | `throttle` 0.25 ± 0.03 → `x` 1 ± 0.1。只检查左右轴。 / Only the horizontal stick axis is checked. |
| 物理轴承 / Physics Bearing | 从 128 RPM 切到舵机，设 90° 并把限速从 30 调至 60 RPM。 / Switch from 128 RPM to servo mode, set 90° and raise the limit from 30 to 60 RPM. | `mode` 1 → `angle` 90° ± 3°。限速保留默认 30 RPM。 / The limit stays at its default of 30 RPM. |

[客户端注册](../src/main/java/io/github/y15173334444/csc_aviation/client/AviationClient.java)和节点注册共用同一份 `CustomNodeType` 声明。[课程脚本](../src/main/java/io/github/y15173334444/csc_aviation/client/AviationTutorials.java)在 `NodeTutorial.Panel` 中用 `Adjustment` 和 `Goal` 按参数键指定演示和练习，接线仍按稳定引脚 ID 匹配。编译和运行都要求 CSC 同时提供 `CustomNodeTutorials.register` 和 `NodeTutorial.Panel`。旧版 1.3.0 开发包仅有接线接口时也需升级。

The [client setup](../src/main/java/io/github/y15173334444/csc_aviation/client/AviationClient.java) reuses the registered `CustomNodeType` instance. The [lesson scripts](../src/main/java/io/github/y15173334444/csc_aviation/client/AviationTutorials.java) use `Adjustment` and `Goal` in `NodeTutorial.Panel` to address controls by parameter key. Wiring uses stable pin IDs. Both compilation and runtime require CSC with `CustomNodeTutorials.register` and `NodeTutorial.Panel`. Upgrade older 1.3.0 builds that only support wiring tutorials.

## 4. 传动、控制与逐叶变距

- 核心检查动力网络、输入面相邻的动力源和共轴两端的配对状态。`RotorDrive` 根据连接状态、输入速度和过载状态决定能否运转。无动力时实际转速归零。应力需求沿用 `4 + 0.02 × |目标 RPM|` SU，按理论输入转速折算为 Create 的应力系数。过载时保留需求，避免反复启停。
- `CyclicPitchNodes` 保留原五个输入 `x, y, s, a, drive`，追加 `yawRpm, yawPitch`。保留两个输出 `rpm, pitch`。油门与 RPM 各保留一个手调值，`rpmMode` 决定第五个引脚的单位，`reverse` 最后取反。两个输出为实际转速和第一片攻角。接线时只读，缺失或非有限输入回零。
- 两种节点只读写承载自身图的设备。蓝图计算机不再提供这两个控制节点。单旋翼和共轴旋翼共用周期变距节点，物理轴承使用自己的控制节点。在 Sable 上也直接使用宿主位置。停图、删除控制节点或读档时撤销旧指令。
- 端盖箭头定义桨盘的前方。二维面板和接线都使用桨盘局部方向，`+x` 为右，`+y` 沿箭头。配套 CSC 在新建节点时把 `s` 初始化为 10°，读取旧图或求值时不替换任何零值。`s=0°` 关闭周期变距，摇杆回中时各片恢复基础攻角。没有自动回正或偏航补偿。
- `CyclicPitchMath` 先按比例把 x、y 限制在单位圆内。单片攻角为 `clamp(a + s × (x sin ψ + y cos ψ), −90°, 90°)`，ψ 是安装角加累计转角。零相位在右，正相位向后增加。按朝上的白帆校准后，前推在右侧增距，右推在后侧增距。桨距对相位的导数使用同一函数，将杆量换成 `(-y, x)`，再乘实际带符号角速度。停转或桨距饱和时变化率为零。
- `RotorPhysics` 在 Sable 每个积分子步后推进一次相位。先在母体局部空间计算安装点，再转换到世界坐标。以薄片中面中心定位，按子级质心偏移和缩放补偿载荷。速度不累积，插值历史由 Sable 每游戏刻更新。

### 4.1 风帆升力、阻力与力矩

正转时叶片局部 +Z 为前进方向，正桨距绕局部 X 轴负向旋转，前缘抬起。反转保留几何桨距。白帆按 Sable 的法向规则计算，零桨距也可能有升力。停转时机身的平移和转动仍可使帆面受力。

在每个 Sable 物理子步积分前，`RotorAerodynamics` 读取机身刚体速度，把机身运动、桨毂自转和周期变距贡献合成为每片叶片的质心速度与角速度。对已注册的帆面调用原生 `sable$contributeLiftAndDrag`。结果已包含子步时间和空气压力。没有额外推力公式。积分后仍按桨毂定位并消除叶片独立漂移，避免重复积分。

`RotorLoad` 将帆面冲量与绕叶片质心的角冲量转入机身局部空间，补上质心间的力臂。按机身聚合全部桨毂，计入已加载叶片及其载荷的质量和惯量，绕合质心计算速度变化，再给机身施加一次等效线冲量和角冲量。轴向反扭矩已包含在力矩内。此折算仅作用于帆面气动力，不改写引擎质量、碰撞或 Create 应力。没有尾桨或反向旋翼时机身会自转。

Sable 会把独立叶片和机身视作不同刚体。主动定位的叶片若再推挤机身，会出现无帆偏转。为此只对每个已组装的叶片子级与所属机身建立无轴锁、无马达的自由约束，禁用这一对刚体之间的接触。此规则覆盖该叶片上的附加方块，保留叶片与其他叶片、世界和其他载具的接触。收起时删除约束，任一端卸载后丢弃临时句柄，重载后重新配对。

A motorless free joint suppresses contact only between each attached blade, including its payload, and the carrier. World, sibling and unrelated body contacts remain enabled. The joint is transient and restored when both bodies are loaded.

本分支的 [Sable 1.2.2 原生库修正](sable-gyro.md) 在惯量主轴系内计算陀螺力矩。原版直接把主惯量用于机身轴，导致相同单旋翼换轴安装时偏转不同。此修正对所有启用陀螺效应的刚体生效，保留反扭矩和自由进动。航空附属不按方位调整气动力。

### 4.2 差动偏航

`yawRpm` 和 `yawPitch` 是两个独立的输入和滑块，范围均为 [−1,1]。未接线时读取手动值。保留原输入和输出的顺序。载入 11 槽旧图时按参数名保留两项差动，9 槽旧图的差动为零。单旋翼忽略两项差动。共轴两端打开同一张图，输出取动力端的实际转速及第一片的攻角。右侧滚动条占用 10 像素，节点总宽度为 180 像素，滑轨跨度为 72 像素。

设下层 d=1，上层 d=−1，r 为应用反向开关后的转速指令，a 为基础攻角。每次控制写入时按以下规则混合。

- 分层转速为 `clamp(d × r − 0.2 × |r| × yawRpm, −512, 512)`。停机时转速差动不产生旋转。限速附近可用差动幅度受限。
- 分层总距为 `clamp(d × a − 10° × yawPitch, −90°, 90°)`。每层在自己的相位上叠加相同方向的周期项，再对最终攻角限幅。两层的桨距变化率分别按本层实际转速计算。
- 两层各自累计转角，写入 `RotorAngle` 和 `UpperRotorAngle`。差动回中只恢复等速反转，角度连续。动力应力为两层限速后的需求之和。断电、过载或指令过期使两层停转。
- 差动力矩绕旋翼轴作用。竖装时机头右转对应绕机身 Y 轴的负角速度，常用升力工况下两个正输入均向右偏航。横装时力矩轴随安装朝向改变。上下帆面分别按实际位置、压力和速度调用 Sable。保留两层的真实冲量与力矩，回中后由气动力和原有阻尼影响偏航。高度差、缺桨或不对称搭建都可能形成剩余偏航。

## 5. 结构存取与交互

| 操作 | 行为 |
|---|---|
| 放置 | 默认四个收起的底座，可调为 1–8 个。修改数量后沿圆周重新均分，按总数自动设置半径 |
| 选叶 | `BladeSelector` 显示静态安装位置，点击编号或状态行轮换。黄色为选中，绿色为组装，蓝色为收起且有载荷 |
| 组装 | 每片独立分配 Sable 子级。底座只含一块无独立物品和掉落的 `blade_base` 薄片。失败时回滚这次创建的地块 |
| 收起 | 先检查所有待收子级，再捕获方块、方块实体和相对根位置的偏移。活动装置、超限结构、缺失子级和嵌套的活动旋翼会阻止收起 |
| 删除或缩量 | 只允许移除已收起且无载荷的底座。缩量先检查整个待删区间，至少保留一个 |
| 拆薄片 | 拆任一配对薄片与拆核心共用同一次结算。全部叶片收进一个核心物品。单片收起请用侧栏 |
| 普通采掘 | 无载荷且可采集时掉空白核心，有载荷时先收起并保存图、结构和安装参数 |
| 潜行扳手 | 即使无载荷也携带图和安装参数。取消破坏或回滚操作时不重复给物 |
| 爆炸 | 在原方块实体移除前尝试收起和结算。世界禁用方块掉落时用扳手取回带载荷的核心 |

活动底座以 UUID 和配对标记关联。只允许当前地块根位置触发联动。采掘和潜行扳手尊重薄片及核心两处的破坏保护。正常收起先解除配对，卸载和移动不触发拆除。暂时找不到核心时保护已配对的根。无配对的旧梁残块可单独清理，不掉核心。

旧版五格梁只移除原预制位置上的内置件。紧贴薄片的风帆和玩家方块保留。旧梁末端有载荷时先捕获完整快照，只合拢旧梁移除后完全空出的径向列，再按 Sable 的面、棱邻接规则检查连通性。无法安全合拢时保留原地块或原模板，阻止不安全的放置。更早的白混凝土梁只在能识别完整原装行时转换，额外白混凝土保留。旧模板未记录偏移时按原零点恢复。

`BladeSnapshot` 对每个轴检查范围和长度，单轴长度最多 64 格。跨区块放置先按地块中心的全局坐标预建区块，写入后核对方块与方块实体。同一刻复用地块时，若原版缓存指向旧区块，通过 `ServerChunkCacheAccessor` 刷新并再次核对。存档保留方块实体，实体由 Sable 迁出，不随模板复制。

## 6. 同步与打印

主仓 `BlockSettingsPanel.revision` 驱动侧栏刷新，拖动和输入过程中延后重建。`BlockSettingsUi.widget` 支持俯视图行。旧主仓可用逐行设置。服务端校验玩家、距离、区块、动作枚举、数值和索引。侧栏只允许调整安装角。设置包不接受手动半径。

服务端存档、侧栏元数据和蓝图数据分开处理。初次跟踪或结构变化时附带核价后的可打印模板，转速包省略结构，调整位置时复用已核价模板。连接臂的地块定位仅发给客户端，不写存档、物品或蓝图。蓝图不携带活动子级标识。设置协议为 5，旧操作编号 5 停用。单片操作固定使用下层 0–7、上层 8–15，避免调数量后跨层选错。整层操作单独传层号，整机收放继续用 −1。

`RotorPrinting` 从模板重新计算材料，忽略历史清单。仅允许收起且可核价的静态方块，拒绝实体、方块实体数据、流体和不支持的状态。同类材料跨底座合并，每种不超过一组。核心本身另收一个空白核心。模板总预算 1 MiB，携带物品的 NBT 估算上限 1.5 MiB，超限时先卸下载荷。打印限制不妨碍正常存档和扳手搬运容器。

## 7. 验证范围与待办

- ✅ 在单人旋翼测试存档中手动确认便携终端可搜索和编辑 Sable 结构上的附属设备。另在存档副本中按中文名称、自定义名和世界坐标查找旋翼核心、物理轴承和蓝图计算机，逐一打开设备图并确认服务端加入编辑会话。
- ✅ [航空节点 GameTest](../src/gametest/java/io/github/y15173334444/csc_aviation/node/AviationCategoryGameTests.java) 验证分类与本机准入，并确认旧图移除「目标坐标」后仍保留两项偏航差动值。
- ✅ 在单人旋翼测试存档副本中手动验证了物理轴承的转速和舵机模式。客户端切换模式时，目标 96 RPM 实测约 95.78 RPM，切回舵机后回到 45°。重新进入存档后配对保持有效。
- ✅ [轴承运动 GameTest](../src/gametest/java/io/github/y15173334444/csc_aviation/bearing/BearingMotionGameTests.java) 覆盖六向安装、跨越 ±180°、限矩、反扭矩、制动和断电滑行。倒挂时分别拆除本体和薄片，载荷均能保留自转并自由下落。
- ✅ [轴承装配 GameTest](../src/gametest/java/io/github/y15173334444/csc_aviation/bearing/BearingAssemblyGameTests.java) 覆盖重载、配对恢复、扳手回滚、单次掉落和载荷保留。拆除后原木桶内仍有 13 颗绿宝石。
- ✅ 单旋翼和共轴反桨分别测试东、南、西、北横放。模型测试覆盖轴向和箭头，GameTest 覆盖背面自动对轴、本机图控制、联动收回、带载搬运和旧竖装存档。Sable 实测核对逐片位置、攻角、推力方向、变距响应和轴向反扭矩。
- ✅ 横放单旋翼分别用无桨机身和 16 格白帆比较东西轴与南北轴。逐刻核对两个机身在各自初始坐标系内的旋翼轴向，并检查无桨进动、带帆位移和轴向自转。
- ✅ [共轴装配 GameTest](../src/gametest/java/io/github/y15173334444/csc_aviation/rotor/CoaxialBlockGameTests.java) 覆盖两格放置、联动拆除、保护、载荷回放、移动和强制替换。另测两层共 16 个底座、分层收放、共用图节点、上下层独立相位及收回后的保存。
- ✅ 共轴飞行测试覆盖 32 面白帆、无差动配平、缺桨、正反转杆向、两种差动单用和叠加。连续 90 刻检测偏航及回中过程，核对每刻上下层转角。
- ✅ 在单人旋翼测试存档中手动操作共轴反桨核心，确认主动偏航正常。
- ✅ 在旋翼测试存档中手动确认底轴旋转和自动吸附正常。[底轴放置 GameTest](../src/gametest/java/io/github/y15173334444/csc_aviation/rotor/RotorGameTests.java) 覆盖单旋翼和共轴核心，验证传动杆与大小齿轮自动对轴、停桨时底轴跟转和断电停转。
- ✅ [帆面 GameTest](../src/gametest/java/io/github/y15173334444/csc_aviation/rotor/RotorAerodynamicsGameTests.java) 覆盖 16 格白帆、正反转配对桨距、无帆对照、停转阻力、周期变距力矩和 512 RPM。
- ✅ 单测覆盖控制优先级、应力、相位、姿态、存档迁移、材料、动作边界和交互。
- ✅ NeoForge GameTest 使用 Sable 1.2.2 和 Rapier 运行，覆盖底轴供能、移动母体、单片变距、跨区块扳手搬运、同刻收放、预览同步和失败回滚。
- ✅ 在 Minecraft 1.21.1 中文图形客户端用脚本操作单人存档，验证单片和全部收放、带载重载、四片周期变距、反转、断电、接线与侧栏键盘焦点。对照服务端的叶片实际姿态和转速复测滑块中点和安装角端点。
- ✅ [薄片 GameTest](../src/gametest/java/io/github/y15173334444/csc_aviation/rotor/RotorPlateGameTests.java) 覆盖朝向、碰撞、直接接帆、带载联动、单次交付、命令移除、保护事件、失配、旧梁和载货容器迁移。
- ✅ 在单客户端加载旋翼测试存档副本。地面旋翼运行在 128 RPM，机上四桨保留 16 面白帆。两组共八个薄片与各自核心等高，半径均为 0.9375 格。
- 🔶 已用独立测试副本在 Sable 2.0.3 和 2.0.7 上复现[机身偏转差异](sable-gyro.md)。该副本调整了自由约束的导入路径，当前附属仍以修正后的 1.2.2 为基线。
- 🔶 尚未实测真实多人联机。Sable 1.2.2 不强加载远离玩家的叶片，需等待子级加载后再尝试收起。
- 🔶 命令或其他模组强制替换方块的路径可能无法阻止移除。若此时收起失败，只能记录警告。搬迁前请先收起全部叶片。
