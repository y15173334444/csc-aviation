# Sable 1.2.2 横放旋翼偏转修正

> ✅ 已在 macOS ARM64 的 NeoForge GameTest 服务器验证。配套文件为 [Sable 本地修正版](../libs/sable-neoforge-1.21.1-1.2.2-gyro.1.jar)。安装说明见 [README](../README.md)，气动力传递见[设计文档 §4.1](aviation-design.md#41-风帆升力阻力与力矩)。

## 定位

将横放的核心和背后马达组成自由机身。每桨装四格白帆，四桨，153.6 RPM，35° 总距，摇杆回中。从静止开始，测量 20 刻后旋翼轴与初始方向的夹角。这个夹角不计绕轴自转。

| 单旋翼 | 原版东西向 | 原版南北向 | 修正后四向 |
|---|---:|---:|---:|
| 核心和马达 | 42.878° | 16.593° | 42.878° |
| 在马达周围对称加八块石头 | 14.657° | 7.987° | 7.987° |

原版的差异跟随机身局部安装轴。将整架机身绕竖轴转 90° 后差异仍在。两组第一子步的局部气动力矩和施加角冲量后的速度变化相同。收掉全部叶片，给机身沿桨轴 9 rad/s、向上 0.4 rad/s 的初始角速度，第一刻就能复现进动差异。

[Sable 的 Rust 接口](https://github.com/ryanhcode/sable/blob/f68bc49a9b715d4e41dbd60118f59b5f1df9cb49/common/src/main/rust/rapier/src/lib.rs#L1076) 用惯量矩阵构造质量属性。矩阵分解得到的三个主惯量分别对应三条主轴。机身换轴安装后，主轴相对机身的方向也会变化。[锁定版 Rapier](https://github.com/ryanhcode/rapier/blob/38e92f117590862481a53df6fc69a5d893e29186/src/dynamics/rigid_body.rs#L1437) 在计算陀螺效应时直接将机身角速度的三个分量与主惯量相乘，遗漏了主轴旋转。

[补丁](../tools/sable-gyro/rapier-principal-axes.patch) 将机身朝向与 `principal_inertia_local_frame` 复合，先将世界角速度转入主轴系，再把更新后的角速度转回世界系。保留原有积分器、阻尼和角动量限幅。所有启用陀螺效应的刚体都会使用修正后的坐标变换。更新 Sable 时用下述回归验证上游是否已修复。

## 上游跟踪

已向 [Sable #1753](https://github.com/ryanhcode/sable/issues/1753) 提交最小复现。Sable 2.0.0 至 2.0.7 均锁定 Rapier 0.32.0 的 `38e92f11`。在独立测试副本中调整自由约束的两处导入后，官方 2.0.3 和 2.0.7 均复现了表中的原版结果。两项回归分别在第 1、4 刻失败。该测试仅用于对照，航空附属仍使用 1.2.2 修正版。

[Rapier 0.35.0](https://github.com/dimforge/rapier/blob/v0.35.0/src/dynamics/rigid_body.rs#L1457-L1466) 已使用复合后的主轴旋转。更换 Sable 依赖时，先确认其实际锁定的 Rapier 版本，再用官方发行包运行下述两项回归，决定是否仍需本地补丁。

## 重建和验证

使用包含上述精确提交的两个本地 Git 仓库。从航空附属根目录执行以下命令。[准备脚本](../tools/sable-gyro/prepare.sh) 将两份源码导出到新目录，保留 Sable 的 Cargo 锁定版本和特性。工具链由 `rust-toolchain.toml` 指定为 `nightly-2026-01-29`。

```sh
bash tools/sable-gyro/prepare.sh ../sable ../rapier ../gyro-build
cd ../gyro-build/native/sable
cargo test --locked --release -p sable_rapier --test gyro_frame
cargo build --locked --release -p sable_rapier --lib --target aarch64-apple-darwin
cp target/aarch64-apple-darwin/release/libsable_rapier.dylib ../../bin/sable_rapier_aarch64_macos.dylib
```

按目标平台分别编译，将产物集中到 `gyro-build/bin`。每行均包含 `x86_64` 与 `aarch64` 两种架构，下表以 `ARCH` 代指。

| 平台 | Rust 目标 | 打包文件名 |
|---|---|---|
| macOS | `ARCH-apple-darwin` | `sable_rapier_ARCH_macos.dylib` |
| Linux | `ARCH-unknown-linux-gnu` | `sable_rapier_ARCH_linux.so` |
| Windows | `ARCH-pc-windows-gnullvm` | `sable_rapier_ARCH_windows.dll` |

本次 macOS 构建保留 Sable 对 x86_64 的 `codegen-units=2`，动态库标识为 `@rpath/libsable_rapier.dylib`。Linux 用 cargo-zigbuild 0.25.1、Zig 0.14.1 和 `--target ARCH-unknown-linux-gnu.2.17`。Windows 使用 Rust 的 gnullvm 目标、rust-lld 和对应的 MinGW 导入库，上游用 MSVC。各平台使用 `--remap-path-prefix` 消除本地构建路径。六个库均与原包对应的 50 个 JNI 导出名称完全一致。仅 macOS ARM64 进行了加载和物理运行测试。

回到航空附属根目录。从修正前的提交导出原始 NeoForge Sable 1.2.2，也可以使用下方 SHA-256 匹配的官方发行包。Java 21 打包工具校验原包 SHA-256 和六份库，保留原有 Java 类、许可证、模组版本与协议，在 `META-INF/csc-aviation-gyro.txt` 中标记修改。

```sh
git show b5b24c3:libs/sable-neoforge-1.21.1-1.2.2.jar > ../sable-stock.jar
java -cp /path/to/lz4-java-1.8.0.jar tools/sable-gyro/PackNatives.java \
  ../sable-stock.jar ../gyro-build/bin ../gyro-build/sable-neoforge-1.21.1-1.2.2-gyro.1.jar
```

- 原始包 SHA-256 为 `15fb660a0d368204b37f3967bfcc48137397b7174ca2945c5635cc4539c755f8`。
- 本次修正版 SHA-256 为 `ebaae51fdc1909697e1252a754a467b240d48bac77df26d81ab1d848d845aa86`。

将待测的 Sable 作为 `libs/` 中唯一的 Sable 主包，保留 Sable Companion。执行 `sh gradlew runGameTestServer -ProtorGameTests --no-daemon`。[两项回归](../src/gametest/java/io/github/y15173334444/csc_aviation/rotor/RotorAerodynamicsGameTests.java) 分别检查无桨刚体进动和带帆飞行。原版分别在第 1 刻和第 4 刻失败。修正版还须满足进动、轴向自转与实际位移断言。
