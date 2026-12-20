# 关于 Live2D 模型浏览器

一个跑在本地的 Live2D 模型浏览与导出工具：扫描多个模型库、实时预览、加入购物车，最后一次性导出到同一个文件夹，导出的结果可以直接拖进「清月」等看板娘项目的「我的库」。

- 作者：[Aerdgareo](https://github.com/Aerdgareo)
- 当前版本：1.0.0
- 技术栈：Java 21 + Spring Boot 3.5

## 代码构成与许可

| 位置 | 内容 | 许可 |
| --- | --- | --- |
| `src/main/java/**` | 后端：多库扫描、模型代理、导入库、购物车导出、自动打开浏览器 | MIT |
| `src/main/resources/application.properties` | 配置 | MIT |
| `src/main/resources/static/index.html` | 页面与前端逻辑 | MIT |
| `src/main/resources/static/live2d/waifu-tips.js`、`waifu.css`、`autoload.js`、`chunk/*` | [live2d-widget](https://github.com/stevenjoezhang/live2d-widget) 的运行时 | **GPL-3.0**（原文见该目录下 [LICENSE](src/main/resources/static/live2d/LICENSE)） |
| `src/main/resources/static/live2d/core/live2dcubismcore-5.min.js`、`live2d.min.js` | Live2D Cubism Core（官方运行时） | Live2D 专有许可，随应用分发 |
| [Releases](../../releases) 里的 zip | 免安装版 / jar 版安装包 | 同上 |

## 许可边界说明

本项目自有代码以 [MIT](LICENSE) 发布；`src/main/resources/static/live2d/` 目录并不是 MIT，而是**逐文件保留原始许可**：

1. **live2d-widget 相关文件是 GPL-3.0**。它们的版权归原作者，本项目没有、也无权把它们改标为 MIT。再分发这些文件时必须保留 `static/live2d/LICENSE` 与文件头部的版权信息，并按 GPL-3.0 提供对应源码。
2. **GPL-3.0 具有传染性**。如果把这些文件与本项目一起作为「组合作品」对外分发，组合作品整体需要满足 GPL-3.0；MIT 只覆盖本仓库中由本项目编写的部分。换句话说：**MIT 不让使用者摆脱 GPL 义务**，只是本项目对自有代码选择了更宽松的条款。
3. **Live2D Cubism Core 不能单独再分发**，只能作为应用的一部分随附；使用它还需遵守 [Live2D 专有软件许可协议](https://www.live2d.com/eula/live2d-proprietary-software-license-agreement_cn.html)。
4. **模型文件不随本仓库分发**。仓库里的 `library/` 目录为空，模型版权归各自的作者，本工具只负责扫描与复制用户本地的文件。

> 如果你打算把这个项目（含 `static/live2d`）再分发或商用，请先确认上述 GPL-3.0 与 Live2D 专有许可的约束；只想用后端那套扫描/导出逻辑的话，MIT 部分可以单独取用。

## 第三方组件

| 组件 | 用途 | 许可 |
| --- | --- | --- |
| [Spring Boot](https://spring.io/projects/spring-boot) | Web 服务与静态资源托管 | Apache-2.0 |
| [live2d-widget](https://github.com/stevenjoezhang/live2d-widget) | 浏览器里的 Live2D 看板娘运行时 | GPL-3.0 |
| [Live2D Cubism Core](https://www.live2d.com/sdk/cubism/) | Cubism 2/5 模型解析与渲染 | Live2D 专有 |
| [Font Awesome Free](https://fontawesome.com/) | `waifu-tips.js` 内联的图标 | CC BY 4.0（图标）/ MIT（代码） |

## 致谢

- live2d-widget 的作者与贡献者，本项目的前端运行时直接来自他们
- Live2D Inc. 提供的 Cubism Core
- 以及把自己的模型分享出来的各位模型作者
