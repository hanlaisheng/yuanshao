# 源勺 · 在线内容包（2.4.0）

不需要重新打包 APK，就能通过服务器给 App 增加新菜谱、步骤图解和配音（旁白音频）。

## 目录结构

```
server/zhuoshao/content/
├─ manifest.json              # 由打包工具生成，接口只认这里的白名单
└─ packs/
   └─ <packId>/               # 例：2026winter；仅字母数字 . _ -，2–61 位
      ├─ pack.json            # 可选：{"id":"2026winter","title":"冬季新菜","version":1,"summary":"...","minApp":"2.4.0"}
      ├─ recipes.json         # 必需：菜谱对象数组，字段与 App 内置菜谱一致
      ├─ img/cover-xxx.jpg    # 封面与步骤图解
      └─ audio/step-1.mp3     # 可选：步骤配音
```

## 菜谱字段（recipes.json）

```json
[
  {
    "id": "luosifen",
    "name": "螺蛳粉",
    "sub": "酸辣鲜香，汤头浓郁",
    "cat": "新手",
    "minutes": 40,
    "difficulty": 2,
    "serves": 2,
    "cover": "img/luosifen-cover.jpg",
    "ingredients": [
      {"g": "主料", "items": [{"name": "干米粉", "qty": 200, "unit": "克"}]}
    ],
    "steps": [
      {
        "title": "泡粉",
        "text": "干米粉冷水泡 30 分钟，泡到能轻松掐断。",
        "tip": "不要用热水泡，容易外软内硬。",
        "sec": 300,
        "img": "img/luosifen-1.jpg",
        "audio": "audio/luosifen-1.mp3"
      }
    ],
    "tips": ["酸笋最后放，味道更足。"]
  }
]
```

- `id` 只用小写字母、数字、下划线或横线；若与内置菜谱 `id` 相同，会**覆盖**内置那道菜。
- `cover`、`steps[i].img`、`steps[i].audio` 都写**包内相对路径**；App 安装时会改写成手机本地 `file://` 地址，离线可用。
- `steps[i].audio` 可选。有配音时，做菜模式朗读这一步会优先播放这段音频；文件缺失或播放失败会自动回退到内置/在线语音合成。
- 图片支持 `jpg/jpeg/png/webp`（建议每张 ≤ 300 KB，宽度 900–1200px）；配音支持 `mp3/m4a`（建议 24–48 kbps 单声道，中文神经语音即可）。
- 单个内容包建议 ≤ 20 MB、菜谱数 ≤ 100；App 端安装时会逐文件校验大小和 SHA-256。

## 发布步骤

1. 新建 `server/zhuoshao/content/packs/<packId>/`，放入 `pack.json`（可选）、`recipes.json`、图片和音频。
2. 在仓库根目录执行：

   ```bash
   php server/tools/build_content_pack.php --version=2026.12.21-1
   ```

   工具会检查菜谱字段与引用的图片/配音是否存在，并重写 `content/manifest.json`（含每个文件的大小与 SHA-256）。

3. 把更新后的 `server/zhuoshao/content/` 上传到服务器同名目录（与 `api/` 同级）。
4. 用户在 App「我的 → 设置 → 更新与关于 → 在线内容包」点「检查内容更新」，再点「安装/更新」即可。

下线某个包（保留文件）：

```bash
php server/tools/build_content_pack.php --disable=<packId>
```

## 接口

- `GET /zhuoshao/api/content.php?action=manifest` → `{ok,schema,version,updated,packs:[{id,title,version,summary,minApp,recipeCount,bytes,files:[{path,size,sha256}],base}]}`
- `GET /zhuoshao/api/content.php?action=file&pack=<id>&path=<rel>` → 文件本体（仅允许清单登记过的文件；路径穿越会被拒绝）
- `GET /zhuoshao/api/content.php?action=probe` → 探活

说明：`content/` 下的内容属于公开静态资源，不含任何账号或密钥；请勿把 `config.php` 或 `data/` 放进本目录。