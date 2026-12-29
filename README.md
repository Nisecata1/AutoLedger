# AutoLedger

AutoLedger 是一个使用纯 Kotlin 编写、无需 Root 权限、以本地存储为主的 Android 自动记账应用。该应用使用 SQLite（通过 Room 持久化库封装）在设备本地保存全部账务数据，不依赖远端业务服务器。

## 技术栈

- **语言**：Kotlin
- **界面框架**：Jetpack Compose 与 Material 3
- **本地存储**：Room（SQLite）
- **后台任务**：WorkManager
- **网络与序列化**：OkHttp 与 `kotlinx.serialization`
- **目标平台**：Android 10 及以上版本（`minSdk = 29`，`compileSdk = 35`）

## 目录结构

- `app/src/main/java/com/autoledger/app/`：应用源代码目录
- `app/src/test/`：JVM 单元测试目录
- `app/schemas/`：Room 数据库表结构导出目录
- `DATA_SAFETY.md`：数据安全与数据库迁移约束文档

## 构建与测试

在项目根目录的 PowerShell 中执行以下命令：

```powershell
# 运行 JVM 单元测试
.\gradlew.bat testDebugUnitTest

# 构建 Debug APK
.\gradlew.bat assembleDebug
```

## 数据安全约定

本项目的数据库迁移约束、原地升级原则与备份规范请查阅 [DATA_SAFETY.md](./DATA_SAFETY.md)。
