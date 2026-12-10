# LoongSim

面向教学的数字电路设计、仿真与 FPGA 实验平台。
在同一个软件中完成画电路、逻辑仿真、可视化端口映射、生成位流和上板运行，支持**龙芯 A7 实验箱**与**远程 FPGA 实验平台**。

**[下载安装包 (Releases)](https://github.com/xuan-xuan7/LoongSim/releases/latest)** · [详细使用手册](docs/user-manual.md) · [完整更新日志](docs/changelog.md) · [文档中心](docs/README.md)

## 主要功能

- **中文电路编辑与仿真**：提供适合教学的组件分组、教学计数器与简化 RAM/ROM，支持中文标签与路径。
- **双平台 FPGA 实现**：支持**龙芯 A7 实验箱**（100 MHz）与**远程 FPGA 实验平台**（50 MHz），电路内部统一高电平有效语义。
- **可视化端口映射**：映射界面展示中文标签与板卡实景资源位置，支持多位端口拆分、数码管（段选 / 4 位十六进制自动译码）及矩阵键盘适配。
- **开箱即用**：Windows 安装包内置 Java、完整开源 FPGA 工具链与 FTDI 驱动；Loongnix 20 `.deb` 包内置精简 JRE 与原生工具链，断网可装。

## 下载与运行

当前版本 **1.4.0** 提供以下安装包：

- **Windows 10/11 x64**：统一支持**龙芯 A7 实验箱**与**远程 FPGA 实验平台**（`LoongSim-1.4.0-master-windows-x64-setup-unsigned.exe`）。
- **Loongnix 20 (LoongArch64)**：离线 `.deb` 安装包，内置 JRE、FPGA 工具链与下载器 `udev` 规则（见 `v1.2.0` Release）。

安装与下载器配置见 [详细使用手册](docs/user-manual.md)。

## 文档

- [详细使用手册](docs/user-manual.md)：从安装、电路仿真到 A7 / 远程 FPGA 上板的完整指南。
- [完整版本更新日志](docs/changelog.md)：自项目建立至今每个版本的详细改动、提交记录与验证范围。
- [开发、架构与打包指南](docs/developer-guide.md)：源码运行、FPGA 后端架构、工具链打包与自动化测试。

## 开源说明

LoongSim 基于 Logisim-evolution 开发，相关源码遵循 [GPLv3](logisim/LICENSE.md)。
所集成的独立工具及依赖分别保留其许可证，具体声明随相应组件分发。
