# 4.1.0 测试记录

2026-12-14，Java 21、Minecraft 1.21.1、NeoForge 21.1.265、Curios 9.5.1+1.21.1。主模组与 PocketCrusher 均完成 Gradle build。使用独立 NeoForge GameTest 服务器，模拟玩家及菜单操作。

加载 PocketCrusher 后，38/38 项自动化测试通过。utilityMenus 覆盖便携末影箱的再次点击、标题栏返回、持物拦截及物品数量。creativeWorkshop 检查创造分类页图标、元件顺序、去重及附属材料。moduleRuntime 检查信标效果与扣费。enderCursorContinuity 连续六次切换，验证没有多余关窗包，且最终关闭仍生效。实际鼠标位置、图标渲染、按钮位置及真人联机未验证。

## 复现

1. 在仓库根目录运行 gradlew.bat -p examples/crusher build。downloads 已包含用于编译的主模组。
2. 在仓库根目录运行 gradlew.bat build -PgameTests -Pcrusher runGameTestServer。检查启动日志包含 pocketcrusher。省略 -Pcrusher 时跳过粉碎机子场景。
3. 单独运行 gradlew.bat build 生成主模组。Linux 下改用 bash gradlew。

## 发布前真人检查

- 备份存档。在 RC6 存档副本中核对改名物品、附魔、各扩展格、拆装和跨维度返回。
- 安装实际使用的整理、小地图、配方查看器与存储终端。调整 GUI 比例，检查边框、悬停、原版燃烧显示和外部面板。验证鼠标持物时快速切换容器、延迟和断线重连。
- 两个独立客户端连入专服，在终端中同时转移物品并核对总数。确认自动化不会使用锁格。分别在保留物品开启和关闭时检查死亡和回收区。
- 以上真人场景及第三方能源、流体接入尚未实测。自动化测试清单与运行摘要见 GameTests.txt。
