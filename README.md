# SnapTally

[![License: MITNC-1.0](https://img.shields.io/badge/License-MITNC--1.0-red.svg)](LICENSE)

**用一句话记账，想了解开销时再展开看。** SnapTally 是一款本地优先的 Android 个人记账应用。常用短句由手机识别，复杂记账、聊天和消费回顾可以接入你选择的模型。

**[下载最新版 APK](https://github.com/haha6464/SnapTally/releases/latest/download/SnapTally.apk)** · [更新说明与 SHA-256 校验值](https://github.com/haha6464/SnapTally/releases/latest) · Android 9.0+

首次打开可点「配置模型 API」设置密钥，也可以跳过配置，直接使用本地记账。

## 试着记一笔

在首页底部输入，发送后就能看到结果。以下示例均为虚构数据，无需配置模型即可试用。

| 输入 | 账本变化 |
| --- | --- |
| 早饭8，午饭18，打车23 | 生成三条独立明细，合计 49 元。改午饭金额时，其他两笔保持原值。 |
| 午饭原价25，优惠6，实付19 | 只记一笔 19 元的餐饮支出。 |
| 午饭18，打车二十几 | 午饭直接入账，打车留待补充。未确认的金额不进入统计。 |
| 昨晚聚餐我先付120，两人平摊 | 付款 120 元，个人支出 60 元，另有 60 元待收。朋友还款后，待收余额归零，收入不变。 |
| Token充值50，租GPU80 | 两笔都归入「数字服务 → AI 与算力」，按标签区分充值和租用。 |

你还可以试试连续输入 **「上月最贵的三笔餐饮？」→「打车23」→「第二笔是哪天的？」**。如果上月有足够的餐饮记录，最后的追问会定位到原排行的第二笔。

## 日常使用

- **账单** · 长按桌面图标可快速输入。明细首行显示分类，第二行显示「时间 | 输入原文」。点明细查看原文或修改账单。分类和关联原账支持搜索。左滑露出删除按钮，误删后可短暂撤销。金额旁的眼睛只控制月卡中支出、收入和结余的显隐，点月支出卡片进入对应月份的总览。
- **分类** · 支持两级分类、40 个手绘图标、配色和标签。点一级分类旁的「＋」新增子类，点分类可改名、换图标或调整顺序。游戏和 AI 与算力归入数字服务。每个一级分类保留「其他」。纠正分类后默认记住相同表达，也可以选择「仅改本次」。
- **聊天** · 自定义角色、称呼和本地回复，搜索或引用历史消息。「新话题」保留长期记忆。删除消息、遗忘偏好和删除账单是独立操作。
- **统计** · 总览默认显示支出构成，可切换到收入，点收入来源展开明细。按个人实际承担金额查看分类构成、日历、年度热力图、趋势和排行。点分类条形图筛选明细，再点子类缩小范围。排行可点环形图或图例筛选明细，高频消费和累计支出按一级分类汇总。大额支出默认筛选单笔个人承担满 100 元的记录，可按币种调整门槛。六个月对比可单独展开。日历支持左右滑动和「回今天」。
- **回顾** · 配置模型后可生成周报、月报、年报和自定义回顾。可以一键选当日、本周、本月、本季或本年，范围截止今天。回顾按生成时间倒序，同批按周期结束日倒序。点两行摘要卡片可阅读完整内容、核对账单或重新分析。温柔搭子、简洁理性和活泼朋友各有写作风格，支持自定义人设。新生成的未读回顾会在下次进入时提醒一次。历史账单改动会刷新统计，已有报告可按需重新分析。

### 外币怎么记？

在「设置 → 记账币种」选择人民币、港币、美元、欧元、日元、英镑或新加坡元。未标币种时使用当前选择。旧版本的账单和咔皮导入记录沿用人民币。切换币种后，账单明细仍会显示所有币种，合计、统计、问答和回顾按当前币种计算，历史金额保持不变。

「自动换算成记账币种」默认关闭。以人民币记账时，输入「午饭40港币」会记下 40 HKD。开启换算后，手机从[欧洲央行](https://www.ecb.europa.eu/stats/policy_and_exchange_rates/euro_reference_exchange_rates/html/index.en.html)下载最新的每日参考汇率表，在本地折算为人民币。汇率请求不含账单或所选币种。参考价与银行卡实际结算价可能不同，详情中可查原币金额、汇率和报价日，也可以按实际扣款修改入账金额。没有可用报价时保留原币，避免混算。

### 删除分类会影响历史账单吗？

在「设置 → 分类与偏好」中左滑一级或二级分类，选择「删除」。确认前可以查看受影响的账单和偏好数量，选择同一收支方向的接收分类。删除一级分类会一并移除其子类。账单、原话、金额和关联流水保留，历史统计按新分类汇总，已有回顾会标记为待更新。以后导入已分类账单时也会沿用这项映射。

「收入」「其他」两个一级分类及各一级分类下的「其他」保留为必需分类。旧版本中已停用的分类仍可恢复使用或删除。

### 什么时候会建议新增子类？

AI 会先把账单记入现有分类。只有归到某个具体一级分类的「其他」、现有子类匹配度不超过 20%、新增价值评分至少 90% 时，才考虑提示。还要满足以下任一条件。

- 近 90 天内至少有 3 个不同日期出现同名同类开销。
- 这笔至少 500 元，原话和模型都明确表明属于周期性开销。

每 30 天最多建议一次。接受后只新增一个子类，移动当前明细并记住偏好。拒绝会保留当前分类，今后不再推荐同一路径。历史导入不会触发提示。

## 安装与构建

在 Android 手机上下载并打开 [SnapTally.apk](https://github.com/haha6464/SnapTally/releases/latest/download/SnapTally.apk)，按系统提示安装。更新时直接覆盖安装即可。如遇签名冲突，请保留原应用，先在应用内导出加密备份，避免卸载时丢失账本。

### 从源码构建

项目使用 Kotlin、Jetpack Compose 和 Room。[正式版发布流程](RELEASING.md) 使用独立的发布签名。

使用 Android Studio 打开仓库根目录，选择 **JDK 17**，安装 **Android SDK Platform 35** 和 **Build Tools 34.0.0**。项目自带 Gradle Wrapper，首次构建需要联网下载依赖。

```sh
git clone https://github.com/haha6464/SnapTally.git
cd SnapTally
./gradlew :app:testDebugUnitTest :app:assemblePersonal
```

Windows PowerShell 下，最后一步使用 `.\gradlew.bat :app:testDebugUnitTest :app:assemblePersonal`。命令行构建前请设置 `JAVA_HOME` 和 `ANDROID_HOME`，或通过 Android Studio 配置 SDK 路径。

| 构建任务 | 输出 |
| --- | --- |
| `:app:assemblePersonal` | `app/build/outputs/apk/personal/app-personal.apk` |
| `:app:assembleDebug` | `app/build/outputs/apk/debug/app-debug.apk` |

`personal` 关闭调试，使用构建机器上的 Android 调试签名。自行构建的 APK 通常无法直接覆盖 GitHub 正式版。换机或更换签名前请先导出加密备份。

## 可选的 AI 功能

在 **设置 → 模型管理** 中编辑 DeepSeek 预设，或添加兼容 Chat Completions 的 HTTPS 服务。填写服务地址、模型 ID 和 API Key，保存后点「测试连接」。模型需支持 JSON 对象输出。记账、分类、问答和回顾可以各自指定主模型及备用模型。点选模型时，底部面板会显示服务地址的主机名和当前选择。

左滑模型卡片，点「删除」并确认，即可移除该配置和本机保存的 API Key。删除主模型后，已指定备用模型的任务会改用该备用模型，其余受影响的任务需要重新选择。删除最后一个模型后，首页会再次显示「配置模型 API」，本地记账和历史数据不受影响。

- 账本保存在应用私有目录的 Room 数据库中，数据库未单独加密。模型密钥由 Android Keystore 保护，备份不包含 API Key。
- 使用 AI 时，当前输入、相关聊天、记忆、汇总及部分账单明细可能发给所选服务。备用模型也可能收到相同任务的数据。请求可能产生费用。
- 离线或识别失败的复杂输入会保留在「聊天」里，联网或配置模型后可能重试。可手动取消待处理项。模型可能误判金额、意图或类别，建议特别核对代付、退款和报销。
- 聊天使用近期上下文与相关片段。回顾使用本地汇总和部分明细，生成时间受网络及 Android 后台调度影响。

## 迁移与备份

**导入咔皮账单**　进入「设置 → 旧账导入」，选择原始 XLSX 文件。先看本地预览，核对笔数、收支合计和异常记录，再确认导入。也可以选择预先整理好的 `.stledger` 文件，直接按内附清单导入，无需重新分类。若原 XLSX 已导入，先预览差异，确认后只替换清单中匹配记录的分类。手动修改的分类也可能被覆盖。该文件内含完整原始账单，未加密，请勿公开。

原始备注和分类会保留，已导入批次可撤销。导出区间重叠时请注意重复记录。如果其他工作表也有交易，请先单独导出收支表。

**AI 重分类**　导入预览中的可选操作，会将交易描述、日期、金额等明细分批发给指定模型。只做本地预览无需 API Key。

**本地备份**　进入「设置 → 备份与恢复」，设置独立密码并选择目录。加密备份包含账单、偏好、角色、聊天和报告。建议将备份另存到其他设备。请保管好密码，恢复会替换当前数据，恢复前先导出当前账本。

## 开发与测试

- [账务与分类](app/src/main/java/dev/snaptally/Ledger.kt) · [存储与后台任务](app/src/main/java/dev/snaptally/Store.kt) · [模型与上下文](app/src/main/java/dev/snaptally/Agent.kt) · [导入与备份](app/src/main/java/dev/snaptally/Files.kt)
- [应用入口](app/src/main/java/dev/snaptally/MainActivity.kt) · [手势与图标](app/src/main/java/dev/snaptally/JournalControls.kt) · [统计](app/src/main/java/dev/snaptally/Stats.kt) · [设置](app/src/main/java/dev/snaptally/Settings.kt)
- [单元测试](app/src/test/java/dev/snaptally/JournalTest.kt) 使用虚构账单。可选的导出校验仅在设置 `SNAPTALLY_TEST_XLSX` 为本地文件绝对路径后运行。使用个人数据测试时请勿公开日志或报告。
- [设备测试](app/src/androidTest/java/dev/snaptally) 使用独立包名 `dev.snaptally.debug` 和临时数据库。在模拟器或测试机运行 `./gradlew :app:connectedDebugAndroidTest`，避免测试工具影响日用安装。

提交问题时请提供 Android 版本、复现步骤和虚构输入。请勿上传真实账单、密钥、聊天记录、备份或未脱敏截图。

## 许可

SnapTally 的原创代码与文档按 [MIT + NO CLAUDE License（MITNC-1.0）](LICENSE) 公开源码。该协议限制 Anthropic 及条款中定义的其他排除方，属于 source-available 许可。详细说明见 [MITNC 上游项目](https://github.com/the-shop/mitnc)。

Gradle Wrapper 保留上游许可及声明，见 [Gradle LICENSE](third-party/gradle/LICENSE) 和 [NOTICE](third-party/gradle/NOTICE)。其他第三方依赖适用各自许可证。
