# 随身九格 · 3×3 客户端页面 API v1

适用 Minecraft 1.21.1、Java 21、NeoForge 21.1.x、PocketGrid 4.1.0。主模组依赖 Curios。示例 HeatDial 只需放入客户端 mods。

## 试用

在已安装的熔炉、高炉或烟熏炉上，按住 Alt 左键点中间的箭头。点新面板中间会在烧炼进度和燃料余量之间切换。再用 Alt 左键切换到下一页，最后回到原页面。不同炉子的显示选择互相独立。本次客户端会话中记忆所选页面。未安装附属时无额外快捷键。

## 编写附属

复制 examples/heatdial 工程，替换 heatdial、包名、类名与 mods.toml 信息。仓库 downloads 下的 PocketGrid JAR 仅用于编译。用 Java 21 在根目录运行 gradlew.bat -p examples/heatdial build，产物在 examples/heatdial/build/libs。独立发布时请勿把主模组的 class 或 JAR 打入附属。开发运行环境需另装 PocketGrid 与 Curios。

在仅客户端加载的 @Mod 构造器里调用

```java
PocketGridPanels.register(
    ResourceLocation.fromNamespaceAndPath("myaddon","kiln"),
    Station.FURNACE, KilnPage::new);
```

入口为 io.github.yiyetang555.pocketgrid.api.client.PocketGridPanels。KilnPage 实现 PocketGridPanels.Page。每个页面有独立的命名空间 ID，重复注册抛出 IllegalArgumentException。多页按 ID 文本顺序轮换。使用不同 ID 可以为同一设备注册多个页面。页面工厂在切换进入时创建实例。

- draw 在 54×54 本地坐标中绘制背景与控件。左上角为 (0,0)，右下角为 (53,53)。鼠标坐标已经换算，可能位于区域外。interactive 为 false 时不要绘制悬停状态。保持 pose 栈平衡，绘制不要越界。
- 设备的实际槽位在 draw 后由主模组覆盖。用 view.station().port(cell) 判断用途，只有 Station.Port.UNUSED 可放交互控件。行列从 0 起算，cell = row * 3 + column。熔炉族 0、5、6 分别为输入、输出、燃料。
- View 提供 anchor()、station()、progress()、energy() 和 item(cell) 副本。进度与能量沿用各设备的同步数据，炉子为 0 到 100。锚点按 row * 7 + column 编号，仅在当前布局有效。不要持久缓存 View。
- hint 返回悬停文字。click 只接收非槽位区的普通左键，Alt 左键由主模组负责。自定义页面打开时默认设备按钮暂停，切回后可继续使用。物品槽、容器同步和冲突保护仍由主模组控制。
- 页面注册到已安装设备，适用于背包、扩展箱子和已接入 PocketGrid 的外部容器。v1 不新增设备存档类型、槽位规则、独立配方或服务端机器。若附属自己联网，服务端须重新验证窗口、玩家权限、设备、输入与消耗，勿信任客户端发送的物品或数量。切勿在专用服务端加载客户端 API。
