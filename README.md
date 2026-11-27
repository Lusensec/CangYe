# 藏页 CangYe

> 一个「只存页面、不做搜索」的 Android 浏览器。

[English](README.en.md) | 简体中文

把想反复看的网页存成卡片，点一下直接进页面。没有地址栏、没有搜索框、没有首页推荐流。

<p align="center">
  <img src="docs/icon-preview.png" width="120" alt="藏页图标" onerror="this.style.display='none'">
</p>

## 它要解决的问题

普通浏览器是「先想搜什么」，藏页是「我想回那个页面」。

日报、文档、教程、看板、后台系统——这些东西你每天都要开，但它们不值得每次从地址栏开始敲。藏页把它们的入口固定在首屏，用起来像一个只属于你的 App 抽屉。

## 功能

- **保存网页**：粘贴网址即存，自动抓取页面标题和站点图标
- **文件夹式分组**：分组就是可展开/收起的文件夹，标题显示组内数量；组内网页缩进显示。网页拖到文件夹标题上即移入该分组
- **分组管理**：新建 / 重命名（标题右侧铅笔）/ 删除（网页退回未分组，不删数据）；`⋮` 菜单可全部展开或全部收起
- **过滤**：按标题、网址或分组实时搜索，搜索时自动展开所有命中的组
- **拖动排序**：长按网页拖动，目标行高亮 + 松手震动反馈，拖到边缘自动滚动；也可在 `⋮` 菜单里上移/下移一位或「移到其他分组」
- **拖动分组**：长按文件夹标题拖动，整个分组连同组内网页一起换位置；拖到「未分组」即移到末尾。`⋮` 菜单里同样有上移 / 下移一位
- **落点看得见**：拖动时目标行的上边缘或下边缘会亮起一条蓝线，线在上边＝松手插到它前面，线在下边＝插到它后面；上下半的判定带 10% 迟滞，手指在中线附近轻微抖动不会让落点来回跳
- **沉浸浏览**：点卡片直接进网页，无地址栏；返回键逐级后退，连点回到列表
- **纯本地**：数据存在 App 私有目录，不联网上传、不需要账号
- **导入导出**：一键导出 JSON 备份，换手机靠它迁移
- **三档外观**：跟随系统 / 强制浅色 / 强制深色，`⋮` 菜单里随时切换，切完立即生效
- **应用内更新**：`⋮` → 检查更新，App 自己去 GitHub 读最新 Release，一键下载并调起系统安装器；覆盖安装后收藏与分组顺序都还在

## 外观主题

`⋮` → **外观主题**，三档可选：

| 模式 | 行为 |
| --- | --- |
| 跟随系统 | 默认。系统开深色就深色，系统切换时界面即时重建 |
| 浅色 | 无论系统设置，始终浅色（状态栏 / 导航栏图标自动转深色） |
| 深色 | 无论系统设置，始终深色 |

实现上没有引入 AndroidX，也没有一处 `if (isDark)` 分支：颜色与样式分别定义在 `res/values/`（浅色）和 `res/values-night/`（深色），强制模式通过 `createConfigurationContext()` 覆写 `uiMode`，让系统资源匹配机制自己去挑对应那套。

## 技术栈

**零 UI 框架**——这是刻意选择，不是省事：

| 层面 | 用了什么 | 没用什么 |
| --- | --- | --- |
| 语言 | Java 8（`-source 8 -target 8`） | Kotlin |
| UI | Android Framework 原生控件（`ListView` / `BaseAdapter` / `PopupMenu` / `AlertDialog` / `WebView`） | AndroidX、Jetpack、Material Components、Compose |
| 构建 | 自写 `build.py` 编排 `aapt2` → `javac` → `d8` → `zipalign` → `apksigner` | Gradle、AGP |
| 依赖 | 无（0 个第三方库，无网络依赖下载） | Retrofit / Glide / Room / Gson… |

这么做的收益很直接：**APK 74 KB**、冷启动只加载自己那 10 个类、没有 AAR 依赖解析也没有 Gradle 守护进程，改一行代码到出包只要约 10 秒。代价是要自己处理那些「框架帮你做了」的事——图标异步加载与内存/磁盘缓存、JSON 持久化与原子写入、列表拖拽排序（没有 `ItemTouchHelper` 就得手接 `DragEvent`，还得自己区分「拖网页」和「拖分组」、自己画落点指示线）、三档主题切换，以及应用内更新（自己解析 Release、自己接 `DownloadManager`，因为连 AndroidX 的 `FileProvider` 都没有）。

## 安装

前往 [Releases](https://github.com/Lusensec/CangYe/releases) 下载最新的 `CangYe-vX.Y.Z.apk`，在手机上允许「安装未知来源应用」即可。

- 最低支持 Android 8.0（API 26）
- 体积约 74 KB，无第三方依赖、无广告、无统计上报

## 自行构建

不依赖 Gradle，直接调 aapt2 / javac / d8 / apksigner 完成构建。

```bash
python build.py          # 构建，输出到 dist/
python build.py install  # 构建并用 adb 覆盖安装到已连接设备
```

环境要求：

| 依赖 | 说明 |
| --- | --- |
| Python 3.8+ | 跑构建脚本 |
| JDK 11+ | 读 `JAVA_HOME`，否则自动探测 Android Studio 自带的 `jbr` |
| Android SDK | 需 `build-tools` 与 `platforms`，读 `ANDROID_HOME` 或 `local.properties` 的 `sdk.dir` |

构建链路：`aapt2 compile` → `aapt2 link` → `javac` → `d8` → 打包注入 `classes.dex` → `zipalign` → `apksigner`。整个过程约 10 秒，不需要联网拉依赖。

## 项目结构

```
AndroidManifest.xml
res/
  layout/          首页、分组标题、列表项、浏览页、编辑弹窗
  drawable/        背景、图标、自适应启动图标
  values/          浅色色板、字符串、浅色主题
  values-night/    深色色板与深色主题（同名资源，按 uiMode 自动切换）
java/com/webnest/app/
  MainActivity.java   首页：文件夹分组 / 展开收起 / 搜索 / 网页与分组拖拽排序 / 分组管理 / 导入导出
  WebActivity.java    浏览页：无地址栏 WebView、进度条、返回键接管
  LinkStore.java      本地 JSON 仓库：网页 + 有序分组（tmp + rename 原子写入）
  LinkAdapter.java    双类型行适配器：分组标题（文件夹图标 / 数量 / 重命名）+ 组内网页
  IconLoader.java     favicon 异步加载，内存 LRU + 磁盘缓存
  Util.java           URL 归一化、标题抓取、favicon、剪贴板、外链
  ThemeHelper.java    三档外观模式：偏好读写 + uiMode 覆写 + 状态栏图标明暗
  Updater.java        检查更新：读 GitHub Release、版本比较、DownloadManager 下载与调起安装器
  DropHint.java       拖拽落点判定：上下半换算 + 迟滞带（纯计算，可脱离 Android 单测）
build.py              构建脚本（工具链自动探测）
```

## 数据与隐私

所有收藏（网页 + 分组顺序）保存在 App 私有目录的 `webnest_links.json`，不需要账号、不上传。网络请求只有两处：添加网页时抓取你指定的那个站点的标题与 favicon；以及你在菜单里点「检查更新」时向 GitHub 查询最新 Release——只在点击时发生，不会后台自动联网。

更新走的是 GitHub 公开接口（`api.github.com/repos/Lusensec/CangYe/releases/latest`，只读、无需 token），下载交给系统 `DownloadManager` 写进公共「下载」目录，再由系统安装器完成覆盖安装。APK 用同一份证书签名，否则安装器会拒绝升级。

## 版本

最新版本见 [Releases](https://github.com/Lusensec/CangYe/releases)。App 首页标题旁显示版本号，与 Release tag 一致。

## 签名说明

仓库**不包含**签名证书（`keystore/` 已在 `.gitignore` 中）。自行构建时脚本会自动生成 `keystore/webnest.jks`。若要让自己的构建产物能覆盖安装官方 APK，需要同一份证书。

## License

[MIT](LICENSE)
