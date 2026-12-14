# 设备接口 v2

包名 io.github.yiyetang555.pocketgrid.api。参考[粉碎机工程](examples/crusher) 和 [入门教程](API.md)。v1 页面接口继续适用，见 ADDONS.md。

## 注册

将主模组 JAR 放在附属的 libs 下作为 compileOnly 依赖，运行时双端分别安装主模组、Curios 和附属。公共 Mod 构造器调用 Machines.register(code, id, machine)。使用自己命名空间的 ResourceLocation 和固定整数编号，建议 1000 到 32000，双端保持一致。资源 ID 持久化，编号用于传输。编号冲突或重复 ID 会拒绝注册。启动后不要动态改动注册表。

Machine.block 返回安装物品，tier 返回最低等级 1 到 4。limit(cell) 为 0 表示交互区域，为 1 至 64 表示物品格。accepts 默认禁止放入，可直接作为输出槽。cell 从左上到右下为 0 到 8。主模组处理物品传输、拆装与 3×3 占位。不要在界面层再存一份背包。

## 服务端

tick 在玩家在线且设备可用时执行。click 只接受非槽位区域的普通左键。请在服务端重新验证所需材料、权限和消耗。Context.get 返回副本，修改后用 set 写回。data 返回当前设备的私有 CompoundTag，随存档及移动保留。meter(index,value) 的四个字段自动同步，范围为 0 至 32767。请勿保留 Context 跨帧使用。

Machines.Recipe 是单一输入和输出的定时处理助手，每轮消耗一份输入。每台设备同一时刻仅运行一个这种配方。复杂配方可在 tick 中访问玩家所在世界的配方管理器，自行处理余物和切换时的进度。

实现 Machine.energy 或 Machine.fluid 可提供 NeoForge IEnergyStorage 或 IFluidHandler。其他附属在逻辑服务端线程用 Machines.energy(player,anchor,id) 或 Machines.fluid(player,anchor,id) 查询。anchor 为左上角行号乘 7 加列号。每次操作重新查询，移动后不要继续使用旧句柄。实现方负责保存和恢复容量及内容。没有自动暴露世界方块管线。

## 客户端

仅在 Dist.CLIENT 入口调用 MachineFaces.register(id,face)。draw 在 54×54 逻辑像素区域绘制，坐标从 0 到 53。View.item 返回物品副本，meter 返回同步字段。主模组最后绘制真实物品槽。hint 提供悬停说明。界面代码不引用服务端设备内部对象，服务端也不要加载客户端类。
