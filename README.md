# CSC: Aviation「航空」

Create: Schematic Compute 的航空附属模组：**周期变距旋翼**。四个独立的 Sable 物理叶片
底座绕着旋翼核心排布，攻角按底座逐个实时下发；核心只吃 Create 应力、输出转速由图里的
目标值决定。

The aviation addon for Create: Schematic Compute: a **cyclic-pitch rotor**. Four
independent Sable physical blade bases orbit the rotor hub, each with its own live attack
angle; the hub consumes Create stress and outputs the graph's target RPM.

## 机制 / Mechanism

- **旋翼核心**（`csc_aviation:cyclic_rotor`）：底部 = Create 动力输入，顶部 = 输出；
  内置变速 —— 输出面转速 = 图里的目标值（与输入转速无关），应力 = 常量 + 输出转速曲线。
- **周期变距节点**（`csc_aviation:cyclic_pitch`）：A 周期变距（x/y/s，二维面板 + 滑块）、
  B 基础攻角（a 滑块）、C RPM/油门双输入（滑块 + 模式循环）、D 旋转方向（开关）。
  控件绑定输入引脚：未接入 = 手动可调；接入 = 只读反馈（显示连线来的值）。
- **物理叶片底座**：每个底座是一个独立 Sable 子级；姿态每物理子步运动学驱动（位置 =
  轮毂 + 径向偏移，朝向 = 方位角 × 攻角），攻角逐底座独立。组装/收起按底座粒度写读
  结构 NBT（跨 plot 的 `StructureTemplate` 快照）。
- **侧栏「方块设置」**：底座数量、组装/收起、逐底座组装切换/半径/角度/删除（带结构的
  底座不能删除）。
- **破坏结算**：战利品表为空，掉落在 `playerDestroy`/`wasExploded`/扳手三路统一成
  「带完整结构 NBT 的核心物品」（预防丢失）。
- **蓝图大印**：核心的安全 NBT 带结构与图，`getRequiredItems` 把每个底座搭载结构的
  消耗清单并入打印需求（防刷）。

## 依赖 / Dependencies

全部强制 / all mandatory: `create_schematic_compute` `[1.3.0,)`（API 兼容区间
`[0.1.0, 0.2.0)`，init 期守门）、`create` `[6.0.10,)`、`sable` `[1.2.2, 2.1)`。

## 构建与运行 / Build & run

```bash
# 1. 先构建主仓 CSC jar（兄弟目录 build/libs 产物）
../create-schematic-compute/gradlew jar

# 2. 构建本模组（编译 + 单测）
./gradlew build
#    对隔离 worktree 的 CSC 产物编译：
#    ./gradlew build -PcscJar=../csc-aviation-api/build/libs/create-schematic-compute-1.3.0.jar

# 3. 开发客户端（--no-daemon 必带）
./gradlew runClient --no-daemon
```

## 姊妹仓 / Sibling repos

| 仓库 / Repo | 关系 / Relation |
|---|---|
| `../create-schematic-compute` | 本体 + 公开 API（编译契约面）/ the body plus the public API |
| `../csc-electric-push` | 首个附属（Sable 推力 + 图控制参考）/ the first addon (Sable thrust + graph reference) |
| `../csc-example-addon` | 公开 API 示例 / the public-API example |

设计文档：[docs/aviation-design.md](docs/aviation-design.md)。
