# HomeTint 图标库格式（第 2 版）

图标库是一个 zip 文件，可以同时包含两类图标：

- **莫奈图标**（A 类）：白色图形 + 透明背景的单色图层，HomeTint 用系统主题色把它画成莫奈图标。
- **彩色图标**（B 类）：普通的彩色应用图标，和图标包里的图标一样。

一个图标库可以只含其中一类，也可以两类都有。

## 文件结构

```
我的图标库.zip
├── hometint-library.json            图标库信息（有它才算第 2 版）
├── cover.png                        可选：封面，正方形，最大 512 px
├── com.tencent.mm/
│   ├── monochrome.png               微信的莫奈图标
│   └── icon.png                     微信的彩色图标
├── com.android.contacts/
│   ├── com.android.contacts.activities.DialtactsActivity_monochrome.png
│   └── com.android.contacts.activities.DialtactsActivity_icon.png
└── icons/
    └── 星星.png                      没有指定应用的莫奈图标，可在应用页手动选
```

- 文件夹名是应用的**包名**。`monochrome.png` / `icon.png` 对整个应用生效；同一个应用有多个入口时，用
  `<完整 Activity 类名>_monochrome.png` / `<完整 Activity 类名>_icon.png` 单独指定某个入口。
- 支持 PNG 和 WebP。

## 图标要求

| 类型 | 尺寸 | 内容 |
|---|---|---|
| 莫奈图标 | 正方形，建议 432 px（最大 432，更大的会缩小） | 白色图形，透明背景；画布是 108 dp 自适应图标画布，图形放在中间约 40% 的范围（和系统的单色图层一样） |
| 彩色图标 | 正方形，建议 192–512 px（更大的会缩小） | 普通彩色图标，可以带透明；形状由作者决定，应用时用户可选「保持原样」或「裁成系统形状」 |

没有透明区域的莫奈图标会被当作彩色图片，自动生成单色图形。

## hometint-library.json

```json
{
  "format": 2,
  "name": "我的图标库",
  "author": "作者名",
  "description": "一句话介绍这个图标库。",
  "version": "1.0"
}
```

| 字段 | 必填 | 说明 |
|---|---|---|
| `format` | 是 | 固定为 `2` |
| `name` | 是 | 图标库名称，最多 80 个字 |
| `author` | 否 | 作者，最多 80 个字 |
| `description` | 否 | 简介，最多 500 个字 |
| `version` | 否 | 版本号，最多 20 个字 |

其他字段会被忽略。HomeTint 导出的图标库还会写入 `app`、`app_version`，仅供参考。

## 兼容旧格式

没有 `hometint-library.json` 的 zip 按以前的规则导入（只导入莫奈图标）：

- `<包名>/monochrome.png`、`<包名>/<Activity>_monochrome.png`（系统重绘的目录结构）；
- 以包名命名的图片，如 `com.tencent.mm.png`；
- 其余图片作为未指定应用的图标，可在应用页手动选。

`format` 为 1 的文件（HomeTint 0.5.0 早期导出）只读取 `name`。

## 导入

导入前会先显示预览：名称、作者、简介、两类图标的数量、能匹配到本机多少个应用，以及全部图标。确认后才会安装。
安装后可以直接「应用」（像图标包一样全局使用），也可以只在个别应用的页面里选用其中的图标。
