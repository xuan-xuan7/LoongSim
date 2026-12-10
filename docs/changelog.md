# LoongSim 完整版本更新日志

本文档按时间倒序完整记录 LoongSim 自项目建立（2026-08-31）至今的所有版本迭代、架构演进、功能新增、缺陷修复与验证情况。

## 版本总览

| 版本 / 阶段 | 日期 | 分支 | 发布平台 | 核心里程碑 |
|---|---|---|---|---|
| **[1.4.0](#2026-12-10--140-仿真核心提速虚拟板卡同步与全面缺陷修复master)** | 2026-12-10 | `master` | Windows x64 | 仿真核心二阶段重写（78 倍高频提速）、虚拟板卡同步与子电路映射、统一三标签波形图、宽敞分线器、ALU 改进与上游 25+ 缺陷修复 |
| **[1.3.0](#2026-12-02--130-合并双平台并统一发布master)** | 2026-12-02 | `master` | Windows x64 | 合并 `remote-fpga` 至 `master`，单安装包同时支持本地 A7 与远程 FPGA 平台 |
| **[1.2.0 (remote-fpga r6)](#2026-12-01--120-remote-fpga-更新r638b14a1)** | 2026-12-01 | `remote-fpga` | Windows x64 | 统一 A7/远程/仿真按键与复位高电平语义；远程映射按面板从左到右排序 |
| **[1.2.0 (remote-fpga r5)](#2026-11-30--120-remote-fpga-首次发布r593fb17b)** | 2026-11-30 | `remote-fpga` | Windows x64 | 新增远程 FPGA 实验平台支持、板卡实景可视化映射、`.circ` 同名位流 |
| **[1.2.0 (master r4)](#2026-11-29--120-master-修复更新r47126c4c)** | 2026-11-29 | `master` | Windows x64 | FPGA 流程、内存 Verilog 生成、Windows 原生路径与更新器修复 |
| **[1.2.0 (master r3)](#2026-11-27--120-master-运行时精简r3d6f84cb)** | 2026-11-27 | `master` | Windows x64 | 精简 16,162 个未使用 Python/Tcl/图标文件，大幅加快 MSI 安装 |
| **[1.2.0 (Loongnix 20)](#2026-11-25--120-loongnix-20-离线安装包发布)** | 2026-11-25 | `loongnix20` | Loongnix 20 | 发布 LoongArch64 离线自包含 `.deb` 安装包（120.9 MB） |
| **[1.2.0 (master r2)](#2026-11-24--120-master-更新器与仓库清理r2f7a206d-b08be10)** | 2026-11-24 | `master` | Windows x64 | 优化更新取消与 UAC 取消处理；清理旧版二进制与 Travis 配置 |
| **[1.2.0 (master 初版/r1)](#2026-11-23--120-master-首次发布01a8af3-5a03045-f5cbca3)** | 2026-11-23 | `master` | Windows x64 | RAM 与教学计数器上板、4 位十六进制数码显示、Windows 一键下载安装更新 |
| **[1.1.0 (同版本更新)](#2026-11-03--110-同版本更新与统一-master-分支31bc25a-927c5ca-86d61ff)** | 2026-11-03 | `master` | Windows x64 | 退役 `logisim-only` 分支；新增检查更新、HDL 修复与安装包精简至 274 MiB |
| **[1.1.0 (首次发布)](#2026-11-02--110-首次发布73887b4-574b78b-1354271)** | 2026-11-02 | `master` | Windows x64 | 首次在 Windows x64 完整集成 Yosys/openXC7/openFPGALoader 闭环流程 |
| **[源码同步](#2026-10-19--源码同步3de47be)** | 2026-10-19 | `master` | — | 将 `logisim-only` 教学与中文增强全部合并回 `master` |
| **[1.0.1-logisim-only](#2026-10-16--101-logisim-only77003f8-5bf9aad历史归档)** | 2026-10-16 | `logisim-only` | Windows x64 | 修复中文文件名/目录保存、UTF-8 编码与大写 `.CIRC` 识别（已停止维护） |
| **[1.0.0-logisim-only](#2026-10-09--10-12--100-logisim-only08523a3--22f9d86历史归档)** | 2026-10-09 | `logisim-only` | Windows x64 | 教学界面简化、五端口计数器、可配置 ALU 与首个 Windows 安装包（已停止维护） |
| **[项目初始化](#2026-08-31--09-02--项目初始化与基础布局764c5c9-cf4144d-b455c47)** | 2026-08-31 | `master` | — | 建立 LoongSim 初始 FPGA 运行时布局与核心定制记录 |

---

## 1.4.0（2026-12-10）

[GitHub Release v1.4.0](https://github.com/xuan-xuan7/LoongSim/releases/tag/v1.4.0)

### 2026-12-10 · 1.4.0 仿真核心提速、虚拟板卡同步与全面缺陷修复（`master`）
- **仿真核心二阶段重写与 78 倍高频提速**：修复 `CircuitWires.getBundleMap()` 跨线程 `invokeAndWait()` 阻塞（加入 `volatile` 快速路径），消除复杂 CPU 在 1 kHz 下掉速至 13 Hz 的瓶颈；重写 `CircuitState` / `Propagator` / `CircuitWires` 脏集合与线束传播，突破 Windows 15.6 ms 节拍上限并取消高频主画布锁步等待，拉齐主画布与虚拟板卡仿真速度。
- **虚拟板卡同步与子电路映射**：移除虚拟板卡独立频率下拉框并直接同步主界面设定频率，实时显示同口径实测频率（`设定: ... · 实测: ...`）；支持子电路内部外设层级映射，修复尾帧丢失、异步复位覆盖上拉输入、多项目互相冻结与窗口关闭遗留定时器等问题。
- **统一三标签页时序波形图**：合并为「信号选择 → 波形显示 → 数值记录」统一窗口，新增支持观测同名 `Tunnel` 并自动去重，修复采样卡死、监听器泄漏、首屏空白及并发修改问题。
- **工程防呆、自动保存与 5.x `.circ` 兼容**：修复 60 秒自动保存恢复脏状态与旧备份残留问题；细化防重叠放置并支持子电路独立缩放/滚动记忆及 4.x/5.x `.circ` 容错导入；精简菜单并高清重绘品牌栏「龙芯教育」Logo 与 `LoongSim v1.4.0` 标识。
- **ALU、分线器与元件样式升级**：ALU `Control = 111` 改为无符号比较（`A < B`）、`011` 保留为有符号比较（`A<B(S)`），中央字样随控制信号实时动态显示运算符号；新增「宽敞样式」分线器（新建默认 2 格间距 + 30px 宽 + 11.5pt 纯黑字号，旧 `.circ` 文件自动保持原端口坐标不断线）；优化位扩展器、非门及受控非门（24px）样式与边界。
- **编辑器、撤销/重做与上游 25+ 项 Bug 修复**：彻底修复左键拖框碰到 `Adder`/`Subtractor`/`SimpleCounter` 抛出 `NullPointerException` 导致画面卡住、多键拖拽中断或失焦锁定画布、撤销/重做位置偏移/脏状态丢失/剪贴板覆盖、`Clock` 在自动仿真开启或暂停态下点击失效、`Pin` 非三态误改无关位、`WiringTool` 幽灵导线、以及 `logisim-evolution` v3.4–v5.1 25 项存储/连线/画布核心缺陷。

---

## 1.3.0（2026-12-02）

[GitHub Release v1.3.0](https://github.com/xuan-xuan7/LoongSim/releases/tag/v1.3.0)

### 2026-12-02 · 1.3.0 合并双平台并统一发布（`master`）
- **合并 `remote-fpga` 至 `master`**：将远程 FPGA 实验平台支持、板卡实景可视化映射、`.circ` 同名位流生成与本地龙芯 A7 实验箱流程合并，提供单一统一安装包。
- **统一三端电平语义**：软件仿真、龙芯 A7 实验箱与远程 FPGA 平台内部统一为高电平有效（`1 = 按下 / 复位有效 / LED 点亮`），A7 物理低电平引脚由底层适配器自动反相。
- **版本号升级**：应用版本号、构建配置与 Windows 安装包统一升级至 `1.3.0`。

---

## 1.2.0 系列（2026-11-23 ～ 2026-12-01）

[GitHub Release v1.2.0](https://github.com/xuan-xuan7/LoongSim/releases/tag/v1.2.0)

### 2026-12-01 · 1.2.0 (`remote-fpga` 更新，r6，`38b14a1`)
- **统一三端按键与复位电平语义（电路侧高电平有效）**：
  - 解决此前龙芯 A7 实验箱 `resetn`、`btn_step[0..1]` 为物理低电平有效，而 Logisim 仿真与远程 FPGA 平台 `reset_btn`、`clock_btn`、`touch_btn[0..3]` 为高电平有效导致同一电路表现不一致的问题。
  - 在 `LoongSimBoardCatalog` 新增 `isActiveLowInput`，在 `FpgaBoardAdapter` 与 `FpgaDisplayMapping` 中为 A7 低电平输入自动生成反相逻辑（单/整端口 `~`，按位混用总线 `^ mask`），并在 `LoongSimFpgaFlow` 综合日志输出适配提示。此后电路内部统一使用 `1 = 按下 / 有效`。
- **远程 FPGA 映射列表按面板从左到右排序**：
  - 修改 `LoongSimBoardCatalog.mappingResources(REMOTE_PLATFORM)`，将带位下标的远程资源按高位到低位降序排列（`dip_sw[31]..dip_sw[0]` 即 SW32 → SW1、`touch_btn[3]..touch_btn[0]` 即 BTN4 → BTN1、`leds[15]..leds[0]` 即 D16 → D1），与实物面板布局一致。
- **测试与发布**：
  - 在 `FpgaTargetPlatformTest` 新增 `activeLowA7InputsAreInvertedAndRemoteMappingMatchesPanelOrder` 单元测试。
  - 重新打包并替换 Release `v1.2.0` 中的 `LoongSim-1.2.0-remote-fpga-windows-x64-setup-unsigned.exe`（安装包修订号 `1.2.0.6`）。

### 2026-11-30 · 1.2.0 (`remote-fpga` 首次发布，r5，`93fb17b`)
- **新增远程 FPGA 实验平台支持**：
  - 新增 `FpgaTargetPlatform` 枚举，支持在 **龙芯 FPGA 实验箱**（100 MHz、`clk`）与 **远程 FPGA 实验平台**（50 MHz、`clk_50M`）之间切换。
  - 集成远程平台 XDC 引脚约束模板（`fpga/boards/remote-fpga/remote-fpga-fbg676.xdc`），完整支持 32 位拨码开关（`dip_sw[0..31]`）、16 颗高电平单色 LED（`leds[0..15]`）、`reset_btn` / `clock_btn` / `touch_btn[0..3]` 及 2 位直驱数码管（7 段段选与 4 位十六进制译码）。
- **远程板卡实景可视化映射**：
  - 新增 `remote-board-front.png` 与 `FpgaResourcePosition` 坐标映射，在映射界面右侧提供板卡位置红框高亮。
- **位流命名与首次映射修复**：
  - 生成的 `.bit` 文件改用当前 `.circ` 文件名命名（如 `my_cpu.bit`），方便区分上传到远程平台的多个工程。
  - 修复首次打开映射对话框时端口标签未同步显示的问题。
- **多分支安装包构建支持**：
  - 为 `package-windows-fpga-installer.ps1` 增加 `-BranchLabel` 参数，生成带分支名的独立 EXE/MSI，避免覆盖 `master` 发行包。

### 2026-11-29 · 1.2.0 (`master` 修复更新，r4，`7126c4c`)
- **FPGA 工作流与原生路径修复**：
  - 修复 `FpgaImplementation`、`FpgaToolProcess`、`WindowsNativePath` 在中文/特殊路径及子进程执行中的边界问题；新增 `WindowsNativePathAndProcessTest`、`FpgaWorkbenchTest`。
- **内存与计数器 Verilog 生成修复**：
  - 修复 `MemoryVerilogGenerator`、`RamVerilogGenerator` 与 `SimpleCounterVerilogGenerator` 的端口和初始化边界问题；新增 `RamAndMemoryVerilogTest`。
- **界面与工程操作修复**：
  - 修复 `FpgaMappingDialog`、`FpgaWorkbench`、`UpdateDialog` 与 `ProjectActions` 的若干交互细节缺陷。

### 2026-11-27 · 1.2.0 (`master` 运行时精简，r3，`d6f84cb`)
- **大幅精简打包后的 A7 运行时体积与文件数**：
  - 在 `copy-windows-a7-runtime.ps1` 中剔除约 16,162 个未使用的 Python 测试/缓存、Tcl 与图标文件，将运行时目录从约 3,274.8 MiB 进一步精简至约 724.3 MiB，显著加快 Windows MSI 安装解压速度。

### 2026-11-25 · 1.2.0 (Loongnix 20 离线安装包发布)
- **发布 Loongnix 20 (LoongArch64) `.deb` 离线包**：
  - 构建 `loongsim_1.2.0.loongnix20.1_loongarch64.deb`（约 120.9 MB，附 `.sha256`），内置精简 Java 11 JRE（49.5 MB）、LoongSim.jar（27.8 MB）与原生 LoongArch64 FPGA 工具链（346.8 MB），复用系统 `python3` 与共享库。
  - 内置 Digilent / Xilinx 兼容下载器 `udev` 规则与桌面快捷方式，支持断网环境 `sudo dpkg -i` 开箱即用。

### 2026-11-24 · 1.2.0 (`master` 更新器与仓库清理，r2，`f7a206d`, `b08be10`)
- **更新下载体验改进**：取消下载时自动清理临时文件；用户取消 UAC 提权弹窗时静默处理，不弹出报错框。
- **仓库历史包袱清理**：移除早期遗留的 `yosys-runtime` 二进制文件、未使用的板卡模型及 Travis CI 配置。

### 2026-11-23 · 1.2.0 (`master` 首次发布，r1，`01a8af3`, `5a03045`, `f5cbca3`)
- **RAM 与教学计数器上板支持**：
  - 新增 A7 存储器综合支持：简化 RAM 为始终异步读取、边沿写入，移除 `OE` 端口，保留 `CLR` 清零端口并拉开默认端点间距；教学计数器 `Max` 端口支持留空或接常量。
- **4 位十六进制数码显示映射**：支持将 4 位数码显示组件直接映射到实验箱数码管（后台自动译码为段信号）。
- **Windows 一键「下载并安装」更新**：在「帮助 → 检查更新」中支持校验后提示保存电路、退出 LoongSim 并自动启动安装器。
- **下载器与驱动增强**：EXE 安装向导内置原版签名 FTDI 驱动；支持兼容的 Digilent 与 Xilinx 下载器识别。

---

## 1.1.0 系列（2026-11-02 ～ 2026-11-03）

[GitHub Release v1.1.0](https://github.com/xuan-xuan7/LoongSim/releases/tag/v1.1.0)

### 2026-11-03 · 1.1.0 同版本更新与统一 `master` 分支（`31bc25a`, `927c5ca`, `86d61ff`）
- **退役 `logisim-only` 分支**：将纯电路分支合并收口，统一基于 `master` 开发与发布，移除旧纯电路打包脚本与对应 Release。
- **新增「帮助 → 检查更新」**：支持联网检查 GitHub Releases、后台下载、进度条、取消与 SHA-256 校验（29 项更新单元测试通过）。
- **电路导出与 HDL 逻辑修复**：修复中文子电路导出、译码器/多路分配器信号名、减法器位宽扩展、移位器选择位、T/J-K/S-R 触发器反馈状态。
- **导出前限制检查**：对当时尚未支持的组件（RAM、SimpleCounter、寄存器电平锁存模式）提前弹窗指出组件名称与位置。
- **安装包大幅精简**：在 Windows 打包阶段剔除未使用的 FPGA 器件数据库（iCE40/ECP5/Gowin 等）与独立工具，仅保留 XC7A200T 必需工具与库，EXE 安装包从初版约 516 MiB 缩减至约 274 MiB。
- **MSI 同版本替换标识**：为刷新安装包分配独立修订版本（`1.1.0.1`），支持同版本覆盖升级。

### 2026-11-02 · 1.1.0 首次发布（`73887b4`, `574b78b`, `1354271`）
- **Windows x64 完整闭环 FPGA 工作流**：
  - 集成锁定版本的 OSS CAD Suite（Yosys/ABC、Python 3.11、openFPGALoader）与 openXC7（nextpnr-xilinx、Project X-Ray、`xc7a200tfbg676-1` 数据库）。
  - 主界面新增 **FPGA 实现** 工作台：1. 端口映射 → 2. 生成位流 → 3. 下载到 FPGA（SRAM 临时配置，带 JTAG 芯片校验与日志）。
- **板卡引脚核对与交互式映射**：
  - 依据龙芯 A7 原理图与引脚表核对 55 个板卡资源，修复 LED 低电平有效适配，实机验证门窗报警电路。
  - 映射窗口支持中文标签保留、两级分类选择、板卡照片红框高亮、多位端口逐位拆分映射。
- **数码管与 4×4 矩阵键盘适配**：
  - 数码管支持独立/整组 7 段段选与 4 位 0～F 译码，自动生成 100 MHz 动态扫描电路。
  - 矩阵键盘支持 4×4 按键映射，自动生成列扫描、5 帧防抖及矩形多键串键抑制逻辑。
- **短路径暂存与文档整理**：采用短路径暂存绕过 WiX 路径长度限制；初步建立 `docs/` 文档目录结构。

---

## 2026-10-19 · 源码同步（`3de47be`）

- 将 `logisim-only` 分支积累的教学界面、中文支持与五端口计数器改动全部同步到 `master`，并保留 `master` 的 FPGA 工作台与综合集成。
- 新增同步后核心到 Verilog 导出、端口映射、时钟封装的兼容性测试，修复导出 Verilog 注释中 `input`/`output` 关键字被误识别为端口声明的 Bug。

---

## 1.0.x 系列（历史归档，已停止维护）

> 对应分支 `logisim-only` 与旧 Release 安装包已于 2026-11-03 退役移除，仅保留 Git 历史标签用于追溯。

### 2026-10-16 · 1.0.1-logisim-only（`77003f8`, `5bf9aad`）
- **中文与 UTF-8 全链路修复**：修复中文文件名与目录的保存/另存为问题（不依赖界面语言），完善中文组合逻辑分析、TXT/CSV 真值表导出（UTF-8 BOM）、中文库路径、大写 `.CIRC` 后缀识别及启动 classpath 缺失容错；增加英文/简中/土耳其语回归测试（共 32 项）。

### 2026-10-09 ～ 10-12 · 1.0.0-logisim-only（`08523a3` ～ `22f9d86`）
- **教学界面与元件精简（`23b313f`）**：重构适合教学的工具箱分组、简化属性面板、统一 LoongSim 图标与外观，新增五端口简化计数器（`Max`/`CLK`/`RST` → `Value`/`Zero`）与可配置位宽 ALU。
- **跨平台打包流水线（`aad377b`, `99e4e38`, `22f9d86`）**：建立基于 JDK 17 `jpackage` 与 WiX 的 Windows 安装包构建脚本，支持显式指定未签名安装包构建，发布纯电路版 Windows 安装包。

---

## 项目初始化（2026-08-31 ～ 2026-09-02）

- **`764c5c9`（2026-08-31）**：初始化 LoongSim 仓库与基于 Logisim-evolution 的 FPGA 运行时目录布局。
- **`cf4144d`、`08523a3`（2026-08-31 ～ 2026-09-02）**：搭建初始打包结构与 `logisim-only` 分支，使用 `b455c47` 记录相对于上游 Logisim-evolution 的核心教学定制说明。

---

[返回文档中心](README.md) · [查看详细使用手册](user-manual.md)
