# 洗烘模块接续备忘（4.5.0）

完整开发记录、真机实测结论与下次接续步骤已同步保存在工作区根目录：
`..\Solu校园_4.3.0_洗烘开发记录与待办.md`

当前最新基线：`Solu校园_4.5_源码`（`4.5.0 / 450`）。

核心接续点：
- 目标小程序：`U净生活`（`appId=2021002174638299`），洗烘子包前缀 `washer/pages/...`。
- 待获取：用户扫描**空闲洗衣机/烘干机**进入选档支付页后，右上角「··· → 复制链接」得到的 `https://ur.alipay.com/...` 短链。
- 拿到链接后：解析 `302 Location` 中的 `scheme` → 更新 `Solu校园_4.5_源码/app/src/main/java/com/hualala/linyu/laundry/LaundryModels.kt` (`UjingQrParser.buildAlipayScanUri`) 与 `LaundryModuleTest.kt` → 重新编译测试、打整合包并覆盖安装。
