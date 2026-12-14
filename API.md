# 为随身九格开发附属

| 目标 | 接口 | 可运行示例 | 安装位置 |
| --- | --- | --- | --- |
| 给已有设备增加显示页 | [页面 API v1](ADDONS.md) | [HeatDial](examples/heatdial/src/main/java/io/github/yiyetang555/heatdial/HeatDial.java) | 客户端 |
| 新增带独立槽位、进度和配方的设备 | [设备 API v2](API-v2.md) | [PocketCrusher](examples/crusher) | 客户端和服务端 |

## 先跑通粉碎机

1. 安装 JDK 21，进入仓库根目录。Windows 使用下方命令，Linux 或 macOS 把 `gradlew.bat` 换成 `./gradlew`。
2. 运行 `gradlew.bat -p examples/crusher build`。示例从 [downloads](downloads) 编译引用主模组，成品在 `examples/crusher/build/libs`。不要把主模组打进附属。
3. 在 Minecraft 1.21.1 的 NeoForge 环境中安装 Curios、PocketGrid 4.1.0 和 PocketCrusher 1.0.0。专服两端要装相同的设备附属。
4. 装备中级或更高的背包元件，准备一个活塞，在改造菜单选活塞，点击空白 3×3 区域。左格放两块圆石，200 游戏刻后应剩一块，右格出现一块沙砾。点下排中间暂停，移动模块后再继续，检查进度和物品。
5. 仅试用页面扩展时可单独运行 `gradlew.bat -p examples/heatdial build`，装入客户端后按 Alt 并左击炉子中间的箭头。

## 从示例改成自己的设备

复制 [crusher 工程](examples/crusher)，同步修改 settings.gradle 的工程名、build.gradle 的模组 ID、[neoforge.mods.toml](examples/crusher/src/main/resources/META-INF/neoforge.mods.toml) 和两个 Java 入口的 @Mod。若移出本仓库，把主模组放进新工程的 libs，修改依赖路径，保留 NeoForge 的 Java 21 配置。

```groovy
dependencies {
    compileOnly files('libs/PocketGrid-1.21.1-4.1.0.jar')
}
```

### 第一步 · 注册设备

[Crusher.java](examples/crusher/src/main/java/dev/pocketexample/Crusher.java) 在公共构造器中注册。复制时换掉示例的 1001 和 pocketcrusher，客户端和服务端保持一致。发布后保持资源 ID 稳定，避免已有存档失去关联。

```java
static final ResourceLocation ID =
    ResourceLocation.fromNamespaceAndPath("pocketcrusher", "crusher");

public Crusher() {
    Machines.register(1001, ID, this);
}
```

### 第二步 · 设计九格

每格占 18×18 逻辑像素。左上格编号 0，按行递增。下表对应示例的实际布局。

| 左列 | 中列 | 右列 |
| --- | --- | --- |
| 0 空白 | 1 活塞图标 | 2 空白 |
| 3 圆石输入 | 4 进度条 | 5 沙砾输出 |
| 6 空白 | 7 暂停与继续 | 8 空白 |

```java
public Item block() { return Items.PISTON; }
public int tier() { return 2; }
public int limit(int cell) { return cell == 3 || cell == 5 ? 64 : 0; }
public boolean accepts(int cell, ItemStack stack) {
    return cell == 3 && stack.is(Items.COBBLESTONE);
}
```

输出格 5 有容量，但拒绝手动放入。按钮格 7 的容量为零，服务端 click 中只处理编号 7。设备对象由多个玩家和位置共享，进度和开关应保存在各自的 Context。

### 第三步 · 处理配方并同步界面

```java
private final Machines.Recipe recipe = new Machines.Recipe(
    s -> s.is(Items.COBBLESTONE), () -> new ItemStack(Items.GRAVEL), 200);

public void tick(Machines.Context ctx) {
    if (!ctx.data().getBoolean("Paused")) recipe.run(ctx, 3, 5);
}
public void click(Machines.Context ctx, int cell) {
    if (cell != 7) return;
    boolean pause = !ctx.data().getBoolean("Paused");
    ctx.data().putBoolean("Paused", pause);
    ctx.meter(1, pause ? 1 : 0);
}
```

配方助手使用私有数据的 Clock 和同步字段 0。示例用字段 1 传递暂停状态。复杂配方要在服务端检查输入与输出容量，再扣材料。不要在渲染回调里执行加工。

### 第四步 · 绘制面板

在 [CrusherClient.java](examples/crusher/src/main/java/dev/pocketexample/CrusherClient.java) 中使用仅客户端加载的入口，调用 `MachineFaces.register(Crusher.ID, this)`。draw 读取 `v.meter(0)` 绘制 0 至 100 的进度，hint 根据格号返回提示。真实物品由主模组绘制。公共入口不要导入客户端渲染类。

## 发布前检查

- 在专服启动时检查 ID 和整数编号是否冲突。只有图标没有交互时，核对槽位 limit、点击编号以及两端的附属版本。
- 测试输出满格、暂停、移动、重新登录和拆除。移除附属前先清空设备并拆除。
- [测试说明](TESTING.md) 包含联动测试命令。[接口源码](src/main/java/io/github/yiyetang555/pocketgrid/api) 包含能量和流体查询方法。
