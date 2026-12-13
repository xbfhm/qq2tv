# QQ 消息屏（QQ2TV）

把手机收到的 QQ 通知，实时显示到电视上。回复仍然在手机上。

两个东西配合使用：

| 端 | APK | 作用 |
| --- | --- | --- |
| 电视 | `QQ2TV-TV_1.0.0.apk` | 开机打开，占满屏幕显示消息，遥控器操作 |
| 手机 | `QQ2TV-Phone_1.0.0.apk` | 监听 QQ 通知，通过同一 WiFi 推给电视 |

电视端下载：https://github.com/xbfhm/qq2tv/releases/download/latest/QQ2TV-TV_1.0.0.apk
手机端下载：https://github.com/xbfhm/qq2tv/releases/download/latest/QQ2TV-Phone_1.0.0.apk

## 电视端使用

1. 安装后打开，标题右侧会显示 `本机 192.168.x.x : 8787`
2. 遥控器：上下选消息，左右翻 5 条，OK 展开全文，菜单键清空，返回退出
3. 屏幕默认常亮；最后 90 秒内有消息时右上角显示「● 手机已连接」

## 手机端使用

1. 安装后打开，点「打开通知使用权设置」，找到「QQ 消息屏 · 手机端」打开开关
   - 如果提示「受限设置」，去 应用信息 → 右上角菜单 → 允许受限设置
2. 点「搜索电视」，会自动发现同一 WiFi 下的电视（也可以手动填电视 IP）
3. 点「发送测试消息」，电视上出现一条消息就说明通了
4. 「转发通知」开关控制是否转发；默认只转发 QQ 和 TIM 的通知

## 原理 / 端口

- 电视端在本机开 TCP `8787`（HTTP `POST /msg`），UDP `8789` 负责局域网自动发现
- 手机端用 `NotificationListenerService` 读取 QQ 通知，直接 POST 给电视
- 不需要服务器，不经过外网，只在局域网内传
- 数据只存在电视内存里，电视端重启即清空

## 编译

GitHub Actions 自动构建（推送到 main 即出包，产物发布到 tag `latest`）。
本地编译需要 Android SDK（`./gradlew assembleDebug`）。

签名固定为 `keystore/qq2tv-release.jks`（alias `qq2tv`，口令 `qq2tv2026`），后续版本可覆盖安装。
