# CSC: Aviation「航空」

[机械动力：蓝图计算机](https://github.com/y15173334444/create-schematic-compute)的航空附属，包含周期变距旋翼和可切换舵机模式的物理轴承。单旋翼和两格共轴反桨核心均支持每层 1–8 个独立的 Sable 叶片底座。叶片随载具移动、转动和变距。核心把 Sable 原生帆面的升力、阻力和力矩传给机身。

An aviation addon for Create: Schematic Compute with cyclic-pitch rotors and a physical bearing with servo control. Single and two-block coaxial hubs drive 1–8 independent Sable blade bases per disk. Blades follow the vehicle and change pitch individually. The hub transfers Sable’s native sail lift, drag and moments to the carrier.

<a id="repository-index"></a>
## 仓库索引 / Repository index

| 仓库 / Repository | 定位 / Role | 内容 / Features |
| --- | --- | --- |
| [create-schematic-compute](https://github.com/y15173334444/create-schematic-compute) | 主仓 / Core | 蓝图计算机、节点图编辑器与附属开发 API / Programmable computers, node graph editor and public addon API |
| [csc-aviation](https://github.com/y15173334444/csc-aviation)（航空） | **主力附属 / Flagship addon** | 周期变距旋翼、共轴反桨核心与物理轴承 / Cyclic-pitch rotors, coaxial hubs and physics bearings |
| [csc-electric-push](https://github.com/y15173334444/csc-electric-push)（电推） | **实战示例 / Practical example** | 用「推进比例」节点和「最大推力」滑块控制 Sable 推进器 / Control a Sable thruster with the Push Ratio node and the Max thrust slider |

## 上手 / Quick start

在创造物品栏打开**机械动力：蓝图计算机**页。`CSC: AVIATION` 横幅下依次是周期变距旋翼核心、共轴反桨核心和物理轴承。鼠标悬停在横幅上时旋翼转动。航空不再单设创造页，三个方块仍可直接搜索。

Open the **Create: Schematic Compute** creative tab. Under `CSC: AVIATION` you’ll find the Cyclic Pitch Rotor Hub, Coaxial Rotor Hub and Physics Bearing, in that order. Hover over the banner to spin the rotors. This section replaces the separate Aviation tab. All three blocks remain searchable.

右键打开设备自己的图，在添加节点菜单或侧栏节点库里展开**航空**。单旋翼和共轴核心可添加「周期变距」，物理轴承可添加「物理轴承」。节点只控制所在设备，装在 Sable 飞行器上也无需填写坐标。名称、引脚和控件随游戏语言切换。悬停查看范围、方向和接线规则。下文用反引号标出参数键。

Right-click the device and open **Aviation** in its add-node menu or sidebar library. Single and coaxial hubs offer **Cyclic Pitch**. Bearings offer **Physics Bearing**. Each node controls its own device, including on Sable craft. Names, pins and controls follow the game language. Hover for ranges, directions and wiring rules. Parameter keys appear in backticks below.

也可用 CSC 便携终端搜索扫描范围内的设备。输入方块名称、自定义名或世界坐标，选中标有紫色菱形的 Sable 设备，点击「编辑」即可打开该设备的图。

You can also use the CSC portable terminal to find devices within scan range. Search by block name, custom name or world coordinates. Select a Sable device marked with a purple diamond and click **Edit** to open its graph.

两种核心都能竖放或横放。点击地面竖放，底面接动力。点击墙面或横轴端面横放，旋翼朝东、南、西或北伸出，背面接动力。横放时端盖箭头固定朝上，扳手不会改变轴向。共轴核心沿轴向占两格，放置前留出第二格。

手持传动杆或齿轮右键动力口即可自动对轴，无需潜行。半轴和黄铜键随输入轴转动，即使旋翼油门为零也会转。空手右键打开图。

Click the ground to mount either hub upright with power from below. Click a wall or the end of a horizontal shaft to face the rotor east, south, west or north with power from the rear. The arrow stays up on horizontal hubs, and a wrench leaves the axis fixed. Leave room for the second coaxial block along that axis.

Right-click the input with a shaft or cogwheel to align it without sneaking. The half shaft and brass keys turn with the input even at zero throttle. Right-click with an empty hand to open the graph.

1. 从创造栏放置周期变距旋翼核心（`csc_aviation:cyclic_rotor`），接入 Create 动力。端盖的小号暗色箭头标记变距杆的上推方向，运转时侧灯亮绿。
2. 右键打开图，选择「航空 → 周期变距」。选择「驱动方式 · 油门」和「转向 · 正转」。把油门设为 0.25、基础桨距（`a`）设为 5°、变距幅度（`s`）设为 15°。将摇杆推到最右侧（左右 +1，前后 0）。
3. 在「方块 → 旋翼核心」中组装全部底座，再运行图。此时「实际转速」应为 128 RPM，「首片桨距」在 −10° 至 20° 之间变化。断电、过载或停止控制后转速归零。
4. 点桨盘图中的编号调整安装角。半径由底座总数决定，单独收起一片不会移动其余叶片。重叠时连续点选或点下方状态行轮换。
5. 停机后把第一格桨叶直接接在薄片朝外的平面上。要单独收起一片，请用侧栏。拆任一已连接的薄片会拆下整个核心，所有桨叶和载荷一起存进同一个核心物品。删除底座前须先清空玩家搭建的部分并收起。

1. Place a cyclic rotor hub from the creative tab and connect it to Create power. The small dark arrow on the cap marks the direction of stick-up input. The side lamps turn green while running.
2. Open the graph and select Aviation → Cyclic Pitch. Select **Drive · Throttle** and **Direction · Forward**. Set **Throttle** to 0.25, **Pitch** (`a`) to 5° and **Range** (`s`) to 15°. Push the stick fully right (L/R +1, F/B 0).
3. Assemble the blades in Block → Rotor Hub and run the graph. Expect **Actual RPM** to read 128 and **Blade 1 pitch** to vary between −10° and 20°. Loss of power, overstress or loss of command stops rotation.
4. Select a numbered mount to adjust its angle. Radius follows the configured count, so retracting one blade leaves the others in place. Click again to cycle through overlapping mounts.
5. Stop the rotor and attach the first blade block directly to the outer face of the plate. Use the sidebar to retract just one blade. Breaking any linked plate dismantles the whole rotor and packs all blades and cargo into one hub item. Clear and retract a mount before deleting it.

## 节点教程 / Node tutorials

空手右键旋翼核心或物理轴承，在右侧节点库的「航空」分组或画布上悬停对应节点，长按 `W` 进入教程。单旋翼和共轴核心共用「周期变距」课。两课都在临时图里进行，无需动力，也不会改动设备。随时按 `Esc` 回到原图。

Right-click the hub or bearing with an empty hand. Hover over its node under **Aviation** in the sidebar library or on the canvas, then hold `W`. Single and coaxial hubs share the **Cyclic Pitch** lesson. Both lessons use a temporary graph, need no power and leave your device untouched. Press `Esc` at any time to return to your graph.

### 手调演示与练习 / Manual controls

点击节点标题右上角的 ▶，或按空格推进对白。展开后，洛星遥会自动演示，正在操作的控件会高亮。演示中可选「跳至结果」，看完可选「再演示」或「继续」。只想学接线时，在开场或练习邀请时选「进入接线」。

Click ▶ at the top right of the node title or press `Space` to advance the dialogue. Once the controls open, StarryNight demonstrates them automatically, highlighting each in turn. Choose **Skip** to see the result, then **Replay** or **Next**. To go straight to wiring, choose **Wiring** at the start or at the practice invitation.

选「我来试试」后，节点会收起并恢复默认值。先点 ▶ 展开，再操作当前高亮的控件。松开鼠标时判定这一步，没达到目标可以重试。练习中也可选「跳过练习」进入接线。

Choose **Try it** to start with a collapsed node and default settings. Click ▶ to open it. Only the highlighted control responds. Release the mouse to check each step and try again if needed. **Skip practice** takes you to wiring.

| 课程 / Lesson | 第一步 / First step | 第二步 / Second step |
| --- | --- | --- |
| 周期变距 / Cyclic Pitch | 油门调到 0.25 ± 0.03 / Set Throttle to 0.25 ± 0.03 | 摇杆推到最右，前后位置不限 / Push the stick fully right at any height |
| 物理轴承 / Physics Bearing | 点「转速模式」切到「舵机模式」 / Click Speed mode to switch to Servo mode | 目标角度调到 90° ± 3° / Set Angle to 90° ± 3° |

### 接线演示与练习 / Wiring

接线从默认值重新开始。接上输入后，对应的手调控件变为只读，信号为 0 也生效。断线后恢复原来的手调值。

Wiring starts from the defaults again. A wire makes its control read-only, even when the signal is zero. Disconnect it to restore the manual setting.

| 课程 / Lesson | 第一步 / First wire | 第二步 / Second wire | 目标 / Goal |
| --- | --- | --- | --- |
| 周期变距 / Cyclic Pitch | 0.25 → 油门/转速 / Throttle/RPM | 10 → 基础桨距 / Base pitch | 128 RPM，桨距 10° / 128 RPM at 10° pitch |
| 物理轴承 / Physics Bearing | 1 → 工作模式 / Mode | 90 → 目标角度 / Target angle | 舵机定位 90°，默认限速 30 RPM / 90° servo target, default 30 RPM limit |

练习时可以先接任意一根线。轴承的工作模式只判断输入是否大于 0.5，所以 90 同接两个输入也能通过。实际搭建时推荐用单独的 1 选择舵机，这样目标角度调到 0° 时仍能保持舵机模式。

In practice, either wire can go first. The bearing accepts 90 on both inputs because Mode selects servo above 0.5. On a real bearing, use a separate 1 for Mode so the servo stays active when you set the angle to 0°.

附属作者可从[客户端注册](src/main/java/io/github/y15173334444/csc_aviation/client/AviationClient.java)、[两课脚本](src/main/java/io/github/y15173334444/csc_aviation/client/AviationTutorials.java)、[双语对白](src/main/resources/assets/csc_aviation/lang)和[课程测试](src/test/java/io/github/y15173334444/csc_aviation/client/AviationTutorialsTest.java)查看完整示例。用 `NodeTutorial.Panel` 声明手调步骤，注册课程时复用注册节点时的 `CustomNodeType` 实例。

For addon authors, see the [client setup](src/main/java/io/github/y15173334444/csc_aviation/client/AviationClient.java), [lesson scripts](src/main/java/io/github/y15173334444/csc_aviation/client/AviationTutorials.java), [translations](src/main/resources/assets/csc_aviation/lang) and [lesson tests](src/test/java/io/github/y15173334444/csc_aviation/client/AviationTutorialsTest.java). Define the manual steps in `NodeTutorial.Panel` and reuse the exact `CustomNodeType` instance from common registration.

## 物理轴承 / Physics Bearing

物理轴承（`csc_aviation:physics_bearing`）六面均可安装，包含倒挂。将传动杆接在背面，正面会自动出现一块可直接搭建的薄片。空手右键轴承本体打开 CSC 图，选择「航空 → 物理轴承」，设好参数后启动图。面向薄片时，顺时针为正。轴承与载荷通过 Sable 旋转关节相连，机身会受到反扭矩。

Mount the physics bearing (`csc_aviation:physics_bearing`) on any face, including ceilings. Connect Create power at the rear and build on the automatic front plate. Right-click the housing with an empty hand, select **Aviation → Physics Bearing** and run the CSC graph. Clockwise is positive when looking at the plate. A Sable hinge transfers the reaction torque to the carrier.

| 引脚 / Pin | 用途 / Function |
| --- | --- |
| 工作模式 / Mode `mode` | 0 连续转动，1 舵机定位。接线值大于 0.5 时进入舵机模式。 / 0 for speed, 1 for servo. A wired value above 0.5 selects servo. |
| 目标转速 / Target RPM `rpm` | 连续转速 −512 到 +512 RPM，0 主动制动。 / Continuous speed from −512 to +512 RPM. Zero brakes. |
| 目标角度 / Target angle `angle` | 相对安装零位的目标角度 −180° 到 +180°，走最短路径。 / Absolute angle relative to installation, from −180° to +180° along the shortest path. |
| 舵机限速 / Servo limit `limit` | 0–512 RPM，新节点默认 30，0 刹停。 / Servo speed limit in RPM, 0–512. New nodes default to 30. Zero brakes. |
| 实测角度 / Actual angle `angle` | 输出薄片相对安装零位的角度。 / Plate angle relative to the installed position. |
| 实测转速 / Actual RPM `rpm` | 输出薄片相对轴承本体的转速。 / Plate speed relative to the housing. |
| 已到位 / At target `arrived` | 舵机有动力且误差在 1° 内、转速在 ±1 RPM 内时输出 1，否则输出 0。 / A powered servo outputs 1 within 1° and ±1 RPM, otherwise 0. |

四个输入都能手调或接线，运行中可以切换模式。试用时切到「舵机模式」，将「目标角度」设为 90°、「舵机限速」设为 30 RPM，薄片会从零位顺时针转四分之一圈。

Each input can be wired or set manually. Change modes while running. For a quarter-turn clockwise from zero, select **Servo mode**, set **Angle** to 90° and **Limit** to 30 RPM.

**拆卸会释放载荷。** 断动力、过载或停止控制图时，轴承仍连接，负载可以自由转动。拆除任一端时薄片和本体一起移除，载荷留在原地成为独立物理体。正常采掘获得一个空白轴承，潜行扳手额外保留图和设置。拆卸前先支撑重物。

**Removal releases the load.** Loss of power, overstress or stopping the controlling graph leaves the joint free to rotate. Removing either end removes both halves. The payload remains a separate moving body. Mining yields one blank bearing. Sneak-wrench to retain its graph and settings. Support heavy loads before removal.

## 共轴反桨核心 / Coaxial Rotor Hub

在创造栏选取 `csc_aviation:coaxial_rotor`，沿轴向留出两格空间。右键任一格打开同一张图。在「方块 → 共轴反桨核心」切换两层桨盘。竖放时显示「下层」「上层」，横放时对应「输入端」「外端」。每层默认 4 片，数量共用，安装角、收放和搭建的结构逐片独立。可收放一片、一层或整机。删减数量时，两层对应底座都要收起且为空。拆任一格或已配对薄片，载荷统一装入一个共轴核心。

两层桨盘离动力面 0.25 和 1.75 格，外端初始错开半个叶片间距。零桨距时，让两层白帆都朝向端盖一侧。对称装帆时，两个方向的反扭矩大致抵消。帆面、质量、气压和来流差异会留下偏航。应力按两层需求相加。单旋翼沿用原控制，忽略两个差动输入。

| 周期变距输入 / Cyclic Pitch | 范围 / Range | 操作 / Action |
|---|---|---|
| 转速差动 / RPM yaw `yawRpm` | −1 … +1 | 每层最多增减指令转速的 20%，各自限速 ±512 RPM / Up to ±20% per disk, capped at ±512 RPM |
| 桨距差动 / Pitch yaw `yawPitch` | −1 … +1 | 每层最多增减 10°，几何攻角限 ±90° / Up to ±10° per disk, capped at ±90° |

两个滑块可独立接线，也可同时使用。在编辑区拖动右侧滚动条查看末行。差动力矩绕旋翼轴作用。竖放时，正常起飞攻角下正值使机头向右，负值向左。回中后恢复等速反转，保留已积累的相位差和物理惯性。「实际转速」和「首片桨距」只报告输入端桨盘的数据。

Place `csc_aviation:coaxial_rotor` with two free blocks along its axis. Right-click either half to open the shared graph. Switch disks in Block → Coaxial Rotor Hub. Lower and upper become input and outer when mounted horizontally. Each disk starts with four plates. Both share the count, with independent angles, cargo and retraction. Retract one blade, a disk or the entire assembly. Clear and retract both slots before deleting a pair. Dismantling either half or a linked plate packs all cargo into one hub.

The disks sit 0.25 and 1.75 blocks from the input face. The outer disk starts half a blade spacing ahead. At zero pitch, face the sails of both disks toward the cap. Balanced sails largely cancel reaction torque. Asymmetric loads and airflow can still produce yaw. Stress is the sum of both disks. Drag the editor scrollbar to reach the two independently wireable yaw sliders. They can be combined. Differential torque acts around the rotor axis. For upright hubs under normal lift, positive turns right and negative turns left. Neutral restores equal opposite speeds, preserving phase and inertia. The two outputs report input-disk RPM and its first blade's pitch. Single rotors ignore both yaw inputs.

## 桨根间距 / Blade spacing

薄片厚 1/4 格，单旋翼的桨盘通过核心中心。下表给出轴心到薄片中面的距离。修改数量会重新均分安装角。旧存档保留安装角，忽略手调半径。旧五格梁改为一片，紧贴桨根的风帆保持原位。仅靠旧梁支撑的远端结构会沿空出的梁段向内靠拢。手调角度或扩建时，请停机检查间距。

Each plate is a quarter block thick. The blade axis passes through the center of the hub. The radius below ends at the middle of the plate. Changing the count redistributes the mounts evenly. Old layouts retain their angles and ignore saved radii. A single plate replaces the old five-block spar. Sails attached to the root stay in place. Cargo supported only by the old spar moves inward across the vacated gaps. Check clearance after changing angles or extending blades.

| 底座总数 / Mounts | 1–4 | 5 | 6 | 7 | 8 |
|---|---:|---:|---:|---:|---:|
| 半径（格）/ Radius (blocks) | 0.9375 | 1.1875 | 1.4375 | 1.6875 | 1.9375 |

## 带帆试飞 / Flight with sails

将核心和马达装在可移动的 Sable 机身上。在四个底座各装四格 Create 白帆。零桨距时，竖放的帆面朝上，横放的帆面朝向端盖。先用低油门试飞。正转时正桨距抬起前缘。反转保留几何桨距，反向安装的成对旋翼可用相反的转速和桨距抵消轴向反扭矩。单旋翼会使自由机身反向自转。无帆的底座本身不产生升力。固定在地面的核心只能演示旋转和变距。若用创造模式物理手杖锁定了机身，手持手杖左击核心或输入端的马达即可解锁。

Mount the hub and motor on a movable Sable carrier. Fit four Create white sails on each of four bases. At zero pitch, face the sails upward on upright hubs and toward the cap on horizontal hubs. Start at low throttle. Positive pitch raises the leading edge at positive RPM. Reversing rotation keeps the geometric pitch. Two matched rotors with opposite RPM and pitch can cancel reaction torque. A single rotor spins a free carrier in the opposite direction. Bare bases generate no lift. A stationary hub in the world only demonstrates rotation and pitch. If the airframe is locked, left-click the hub or motor with the Creative Physics Staff to release it.

## 控制和保存 / Controls and storage

- 正对端盖看，「前后倾斜」（`y`）为正时沿箭头前倾，「左右倾斜」（`x`）为正时向桨盘右侧倾斜。横放时推力沿水平轴向，变距方向随载具转动。新节点的变距幅度 `s` 默认为 10°。旧图保留原值，`s=0°` 时摇杆不起作用。回中后所有桨叶恢复基础桨距，机身保留惯性，不自动回正或抵消偏航。
- 「油门/转速」（`drive`）共用一个输入。「驱动方式」（`rpmMode`）选择油门（`throttle`，±1）或目标转速（`rpm`，±512 RPM）。「转向」（`reverse`）切到反转时将指令取反。接线优先于手调，信号为 0 也生效。摇杆两轴可分别接线。输出为「实际转速」（`rpm`）和「首片桨距」（`pitch`）。
- 用潜行扳手保留图和结构。普通采掘空核心得到空白物品，带结构时保留数据。移动装置、超限结构或尚未加载的底座会阻止收起。单轴上限 64 格，携带数据预算 1.5 MiB。
- 蓝图打印前先收起全部叶片。只接受可核价的静态方块，单种材料合计最多一组，快照总预算 1 MiB。容器和其他方块实体仅支持搬运，不支持打印。

Looking at the cap, push up (`+y`) along the arrow or right (`+x`) toward the right side of the disk. Horizontal rotors produce thrust along their shaft. Both control axes turn with the craft. New nodes start with 10° of cyclic amplitude (`s`). Existing nodes keep their settings, including 0° to disable cyclic pitch. Centering the stick returns all blades to collective pitch while the hull retains its inertia. There is no automatic leveling or yaw compensation.

**Drive** (`rpmMode`) selects throttle (`throttle`, ±1) or speed (`rpm`, ±512 RPM) for the shared **Throttle/RPM** input (`drive`). **Direction · Reverse** (`reverse`) negates the command. Wired values override manual settings even at zero. Each stick axis can be wired separately. Outputs report **Actual RPM** (`rpm`) and **Blade 1 pitch** (`pitch`).

Sneak-wrench to keep the graph and cargo. Mining an empty hub drops a blank item. Stop moving contraptions before retracting. A stored blade spans at most 64 blocks per axis. Packed item data is limited to 1.5 MiB. Retract all blades before printing. Only safely priced static blocks can be printed, with one stack per material and a 1 MiB total template budget. Move containers with a wrench instead.

## 构建与运行 / Build and run

Java 21 · Minecraft 1.21.1 · NeoForge 21.1.233 · Create 6.0.10 · CSC 1.3.0 · [Sable 1.2.2](https://github.com/ryanhcode/sable/tree/mc1.21.1-1.2.2-neoforge)

本分支在 `libs/` 中提供 [Sable 1.2.2 本地修正版](docs/sable-gyro.md)。它修复了横放旋翼因安装方向不同而产生的额外偏转，影响所有启用陀螺效应的 Sable 刚体。单人游戏替换客户端的 Sable，多人游戏在服务端和客户端使用同一份 `-gyro.1.jar`，移除原版后重启。只更新航空附属不会应用此修复。

This branch includes a [locally patched Sable 1.2.2](docs/sable-gyro.md) in `libs/`. It fixes orientation-dependent drift and affects all Sable bodies with gyroscopic forces enabled. Replace stock Sable with the `-gyro.1.jar` on the client for single-player, or on both server and clients for multiplayer. Keep only one Sable JAR and restart. Updating Aviation alone leaves the original physics in place.

**编译和运行均需同时提供 `CustomNodeTutorials.register` 和 `NodeTutorial.Panel` 的 CSC。** 旧版 1.3.0 开发包即使支持接线教程，缺少手调接口也无法使用。将配套源码放在同级目录，或给下方附属的 Gradle 命令加上 `-PcscJar=/path/to/create-schematic-compute-1.3.0.jar`。其他必需接口包括 `CreativeTabSections.register`、`CustomNodes.registerCategory` 和 `CustomNodes.registerLegacyParameters`。

**Building and running Aviation requires CSC with both `CustomNodeTutorials.register` and `NodeTutorial.Panel`.** Older 1.3.0 development builds that support only wiring lessons are incompatible. Keep the paired repositories side by side or pass `-PcscJar=/path/to/create-schematic-compute-1.3.0.jar` to the addon Gradle commands below. Aviation also requires `CreativeTabSections.register`, `CustomNodes.registerCategory` and `CustomNodes.registerLegacyParameters`.

旧图加载时保留原接线和两项差动值。原来在蓝图机上使用的航空控制节点需要移到对应设备的图中。多人游戏两端请安装相同的主模组和附属包，设置协议为 5。

Existing graphs retain wiring and both yaw settings. Move any aviation controls previously on a blueprint computer to the corresponding device’s graph. Install matching host and addon builds on both sides of multiplayer connections. Settings use protocol 5.

```sh
(cd ../create-schematic-compute && sh gradlew jar --no-daemon)
sh gradlew build --no-daemon
sh gradlew runGameTestServer -ProtorGameTests --no-daemon
sh gradlew runClient --no-daemon
```

[设计和边界 / Design and limits](docs/aviation-design.md) · [可选运行依赖 / Optional runtime mods](content-mods/README.md)
