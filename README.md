<div align="center">
  <img src="app/src/main/ic_launcher-playstore.png" width="150" alt="Earworm Diary Logo">
  <h1>🎵 耳虫日记 (Earworm Diary)</h1>
  <p><b>捕捉每日清晨，脑海中盘旋的那段旋律。</b></p>

  <p>
    <img src="https://img.shields.io/badge/Kotlin-2.0.21-blue.svg?logo=kotlin" alt="Kotlin">
    <img src="https://img.shields.io/badge/Jetpack_Compose-Material_3-4285F4.svg?logo=android" alt="Compose">
    <img src="https://img.shields.io/badge/Min_SDK-26-green.svg" alt="Min SDK 26">
    <img src="https://img.shields.io/badge/License-MIT-yellow.svg" alt="License">
  </p>
</div>

## 📖 简介

你是否也有过这样的时刻：清晨醒来，脑海中莫名循环着一段旋律；或是在某个普通的瞬间，突然被一首歌击中？

**耳虫日记** 是一款专注于记录“耳虫现象”（Earworm）的 Android 应用。它把每天浮现在脑海里的旋律整理成可回看、可分类、可导出的音乐日历，也能追踪同一首歌反复出现的日子，让零散的听觉记忆沉淀为个人音乐日志。

---

## 📱 界面与功能预览

<table align="center">
  <tr>
    <td align="center" width="25%">
      <img src="images/todayscreen.jpg" width="166" alt="今日旋律">
    </td>
    <td align="center" width="25%">
      <img src="images/calendar.jpg" width="166" alt="耳虫日历">
    </td>
    <td align="center" width="25%">
      <img src="images/earworm-card.jpg" width="166" alt="耳虫卡片">
    </td>
    <td align="center" width="25%">
      <img src="images/search.jpg" width="166" alt="选择记录">
    </td>
  </tr>
  <tr>
    <td align="center">
      <b>🎵 今日旋律</b><br>
      <sub>支持单日记录 1 到 3 首歌，并为每首歌分别设置类别，适合记录同一天的多重耳虫。</sub>
    </td>
    <td align="center">
      <b>📅 耳虫日历</b><br>
      <sub>用专辑封面重建月历视图，按日期回看当日记录与分类信息。</sub>
    </td>
    <td align="center">
      <b>🎴 耳虫卡片</b><br>
      <sub>沿时间线查看一首歌的出现日期与类别，点击日期回到日历，也可直接调整历史分类。</sub>
    </td>
    <td align="center">
      <b>🔎 混合搜索</b><br>
      <sub>支持歌名/歌手/歌词检索，优先检索本地音乐，也可通过网易云音乐、QQ 音乐或纯文本补全记录。</sub>
    </td>
  </tr>
  <tr>
    <td align="center" width="25%">
      <img src="images/settings-export.jpg" width="166" alt="导出设置">
    </td>
    <td align="center" width="25%">
      <img src="images/category-management.jpg" width="166" alt="类别管理">
    </td>
    <td align="center" width="25%">
      <img src="images/category-stats.jpg" width="166" alt="类别统计">
    </td>
    <td align="center" width="25%">
      <img src="images/earworm-history.jpg" width="166" alt="历史耳虫">
    </td>
  </tr>
  <tr>
    <td align="center">
      <b>📤 区间导出</b><br>
      <sub>支持按月份导出耳虫日历图片，也支持按年份或自定义起止日期导出 JSON 数据。</sub>
    </td>
    <td align="center">
      <b>🗂️ 类别管理</b><br>
      <sub>可维护活跃类别与已归档类别，支持排序、编辑、删除和长期整理。</sub>
    </td>
    <td align="center">
      <b>📊 类别统计</b><br>
      <sub>查看类别中的歌曲数量与出现次数，支持按最近出现或出现频次排序。</sub>
    </td>
    <td align="center">
      <b>🕰️ 历史耳虫</b><br>
      <sub>按歌名或歌手离线检索已有记录，支持拼音与假名罗马字，回看最近出现日期和累计次数。</sub>
    </td>
  </tr>
</table>

---

## ✨ 核心特性

### 🎼 单日可记录 1 到 3 首歌

- 支持一天内记录 1 首、2 首或 3 首歌，适合“同一天脑内循环多首歌”的情况。
- 已有记录可继续追加歌曲，也可以按单首进行更换、删除或整体替换。
- 每首歌都可以独立设置类别，便于后续统计和归档。

### 🔎 本地优先的混合检索

- 支持歌名/歌手、歌词检索。
- 优先扫描本地音频文件并解析封面、标题、歌手等信息。
- 当本地库未命中时，可继续使用网易云音乐或 QQ 音乐搜索补全记录，也可直接输入歌曲 ID 精准匹配。
- 支持纯文本记录、网络记录与本地文件记录共存。
- 新下载到本地的歌曲可自动关联已有文本/网络记录，减少重复整理成本。

### 📅 可视化耳虫日历

- 使用专辑封面填充月历单元格，直观看到整个月的“耳虫分布”。
- 支持按年/月快速跳转，并点击具体日期查看详细记录。
- 当天若记录多首歌，会在视觉上进行拆分展示，而不是压缩成单条文本。

### 🕰️ 历史耳虫检索

- 从今日或日历页进入历史搜索，按歌名、歌手查找已有记录，全程离线可用。
- 支持中文拼音及首字母、日文假名罗马字检索，也可用空格组合多个关键词。
- 同一首歌的历史记录合并展示，显示最近出现日期、累计出现次数及使用过的类别；次数按不同日期统计。
- 从搜索结果查看耳虫卡片、跳转日历后，可返回原列表，保留搜索词和滚动位置。

### 🎴 耳虫卡片与时间线

- 点击日历、历史搜索或类别统计中的歌曲卡片，展开这首歌的历史面板。
- 按时间线列出出现日期及当天类别，点击日期即可回到日历中的对应记录。
- 点击顶部类别标签，可批量调整这首歌使用该类别的历史记录；也可单独修改某一天的类别。

### 🗂️ 类别管理、归档与统计

- 支持自定义类别，并为每条歌曲记录单独打标签。
- 类别可排序、编辑、删除，也支持归档不再继续使用的类别。
- 归档后的类别不会破坏历史数据，仍可继续查看该类别下的全部歌曲记录。
- 可从类别页进入统计视图，查看歌曲数量、累计出现次数，并切换按最近出现或出现频次排序。
- 未分类记录集中展示，便于查漏补标；点击统计中的歌曲可继续查看完整时间线。

### 🎨 随封面变化的沉浸背景

- 以今日歌曲的专辑封面生成高斯模糊渐变背景，多首歌曲时融合各自的封面色彩。
- 今日、日历、搜索及设置等页面共用同一背景，滑动切换时保持视觉连续，底栏与系统栏同步协调。
- 日历区块与歌曲卡片采用深色半透明底和细描边，卡片之间的留白透出封面背景，文字保持清晰。
- 弹窗与历史面板使用更实的深色表面；没有今日记录时，回落为统一的深色背景。

### 📤 数据导入导出

- 支持导出 JSON 数据，默认可导出全部记录。
- 支持按年份快捷导出，也支持手动指定起止日期导出。
- 导出的 JSON 会保留多首歌曲记录与类别信息，便于备份与迁移。
- 支持从 JSON 导入数据；相同日期的记录会被覆盖，本地找不到歌曲时会自动降级为纯文字记录。

### 🖼️ 耳虫日历图片导出

- 支持按月份范围导出耳虫日历图片。
- 最少可导出 1 个月，最多可连续导出 12 个月。
- 导出图片会保存到 `Pictures/EarwormDiary`，适合做长期存档或分享。

### 🛡️ 离线优先与本地存储

- 应用数据默认保存在本地，无需依赖云端服务。
- 分类与日记记录都以本地文件形式保存，便于用户掌控和备份。
- 无账号系统、无同步前提，更适合作为私人音乐日志使用。

---

## 🛠️ 技术栈

- **语言**: [Kotlin](https://kotlinlang.org/)
- **UI**: [Jetpack Compose](https://developer.android.com/jetpack/compose) + Material 3
- **导航**: Navigation Compose
- **图片加载**: [Coil](https://coil-kt.github.io/coil/)
- **文件导出/导入**: Android `DocumentFile` / SAF
- **数据持久化**: 本地 JSON 文件存储
- **音乐搜索补全**: 网易云音乐 API / QQ 音乐 API

---

## 🚀 快速开始

前往 [Releases](https://github.com/WatanabeChika/EarwormDiary/releases) 页面下载最新 APK 并安装。
