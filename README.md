# Live2D 模型浏览器

一个跑在本地的小工具：把散落在硬盘各处的 Live2D 模型集中浏览、实时预览、挑选，最后一次性导出到同一个文件夹。

导出的文件夹里每个模型一个子文件夹，可以直接拿去给任意 Live2D 看板娘项目使用。

## 功能

- **多库扫描**：配置多个模型根目录，启动后一次性扫描出全部模型
- **实时预览**：点左侧模型即可在页面右下角加载，确认可用再挑
- **购物车**：连续挑选多个模型，最后一次性导出
- **导入库**：页面上直接选择新目录，记录的路径重启后仍然有效（只记录路径，不复制、不移动原始文件）
- **一键导出**：每个模型导出成独立子文件夹，互不覆盖，导出后可直接打开所在文件夹
- **双击即用**：启动后自动打开浏览器并保留一个控制台窗口，关掉浏览器页面后程序会自动退出
- **预览可缩放拖动**：滚轮缩放模型，按住模型可拖到任意位置，双击复位；加载模型时有加载提示

## 快速开始

### 方式一：下载免安装包（Windows x64，推荐）

1. 到 [Releases](../../releases) 下载 `Live2D-Browser-1.0.0-win-x64.zip`
2. 解压后双击 `开始使用.bat`（或进入 `Live2D-Browser` 文件夹双击 `Live2D-Browser.exe`）
3. 浏览器会自动打开 <http://127.0.0.1:8090/>，没打开就手动访问
4. 用完关掉黑色控制台窗口即退出

免安装包自带 Java 运行时，不需要另外装 JDK。

### 方式二：下载 jar 版（已装 JDK 21 时体积更小）

1. 到 [Releases](../../releases) 下载 `Live2D-Browser-1.0.0-jar.zip`（18 MB）
2. 解压后双击 `启动.bat`，或执行 `java -jar live2d-browser-0.0.1-SNAPSHOT.jar`
3. 浏览器打开 <http://127.0.0.1:8090/>

### 方式三：源码运行（需要 JDK 21）

```bash
git clone https://github.com/Aerdgareo/live2d-browser.git
cd live2d-browser
mvnw.cmd spring-boot:run        # Windows
./mvnw spring-boot:run          # macOS / Linux
```

然后打开 <http://127.0.0.1:8090/>。

## 怎么用

1. 左侧列表点模型名字，右下角会实时预览
2. 满意的模型点「加入购物车」，可以连续选多个
3. 右上角「购物车」→「导出到文件夹」
4. 完成后点「打开文件夹」就能看到导出的模型文件

页面一个模型都没有，说明库目录里没有找到 `.model3.json` / `.model.json`：
点页面上的「选择模型库文件夹」指定你的模型目录，或者把模型放进下面的自带目录后点「重新扫描」。

## 模型从哪里来

| 来源 | 位置 |
| --- | --- |
| 自带目录 | `~/Live2DBrowser/library`（把模型文件夹丢进去即可） |
| 导入库 | 页面上选择的任意目录，记录在 `~/.live2d-browser-roots.json` |
| 配置目录 | `application.properties` 里的 `library.roots`，默认留空，多个目录用英文逗号分隔 |

## 导出的模型去哪了

```
~/Live2DBrowser/exports/live2d-models-日期-时间/
└── 模型名/
    ├── 模型名.model3.json
    └── ...
```

每个模型一个子文件夹，多次导出不会互相覆盖。

## 配置

所有配置都在 `src/main/resources/application.properties`，也可以用命令行参数覆盖：

| 配置项 | 默认值 | 说明 |
| --- | --- | --- |
| `server.port` | `8090` | 服务端口 |
| `app.open-browser` | `true` | 启动后是否自动打开浏览器 |
| `library.roots` | （空） | 额外要扫描的模型目录，多个用英文逗号分隔 |
| `library.local` | `~/Live2DBrowser/library` | 自带模型目录 |
| `library.export` | `~/Live2DBrowser/exports` | 导出目录 |
| `library.roots-file` | `~/.live2d-browser-roots.json` | 「导入库」记录的存放位置 |

示例：

```bash
Live2D-Browser.exe --server.port=8091 --app.open-browser=false
```

## 构建

```bash
mvnw.cmd -DskipTests package        # 打包成 jar
```

免安装 Windows 包用 JDK 自带的 jpackage 生成：

```bash
jpackage --type app-image --name Live2D-Browser --input target --main-jar live2d-browser-0.0.1-SNAPSHOT.jar --main-class org.springframework.boot.loader.launch.JarLauncher --java-options "-Dfile.encoding=UTF-8"
```

## 目录结构

```
src/main/java/com/example/live2d_browser/
├── Live2dBrowserApplication.java     启动类
├── AppStartup.java                   启动完成后自动开浏览器
└── controller/LibraryController.java 多库扫描 / 模型代理 / 导入库 / 购物车导出
src/main/resources/
├── application.properties
└── static/                           页面与 Live2D 运行时
```

## 常见问题

- **8090 端口被占用、窗口一闪而过**：换端口启动，`Live2D-Browser.exe --server.port=8091`
- **不想自动打开浏览器**：`Live2D-Browser.exe --app.open-browser=false`
- **关掉页面后进程还在跑**：默认会在几秒内自动退出（由 `app.exit-on-page-close=true` 控制）；万一没退，用任务管理器结束 `Live2D-Browser.exe` 或执行 `taskkill /IM Live2D-Browser.exe /F`
- **模型加载失败**：确认模型目录里同时有 `.model3.json` 和贴图文件，路径里尽量不要有特殊字符
- **macOS / Linux**：直接 `./mvnw spring-boot:run` 运行，或自行用 jpackage 打包

## License

[GPL-3.0](LICENSE)。本项目整体以 GNU General Public License v3.0 发布：可以自由使用、修改、再分发，但再分发时需同样以 GPL-3.0 开源并提供完整源码。

`src/main/resources/static/live2d/` 中的 Live2D Widget 运行时来自 [live2d-widget](https://github.com/stevenjoezhang/live2d-widget)，原本就是 GPL-3.0，与本项目许可一致；Live2D Cubism Core 归 Live2D Inc. 所有，随应用分发需遵守其专有许可。

第三方组件、致谢与再分发注意事项见 [ABOUT.md](ABOUT.md)。

Live2D Cubism Core 使用前请阅读 [Live2D 官方许可](https://www.live2d.com/eula/live2d-proprietary-software-license-agreement_cn.html)。
