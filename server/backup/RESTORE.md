# 源勺服务端 · 备份与恢复演练（2.1.1）

服务端数据库只有两个需要备份的文件（其实是一组）：`zhuoshao/data/zhuoshao.sqlite`。
`data/tts-cache/`（在线语音缓存，7 天过期自动清）、`data/ratelimit/`（限流计数）**不需要备份**。

> 脚本位置：`server/backup/backup.php`。只能在命令行运行，浏览器访问会返回 403。依赖 PHP 的 `pdo_sqlite`，不需要 `sqlite3` 命令行。

## 1. 备份脚本做什么

- `VACUUM INTO` 生成一致性快照（不是裸 `cp`，不会拷到写一半的库；如主机有 `sqlite3` 命令行，`.backup` 等价，二选一即可）。
- 输出 `zhuoshao-YYYYmmdd-HHMMSS.sqlite`，写完立刻 `PRAGMA integrity_check` 并要求为 `ok`，失败自动删掉并报错退出码 1。
- 自动轮转：默认保留最新 30 份（`--keep=7..90`）。
- 拒绝把备份写进 `data/` 目录；`--out` 必须是 **Web 根目录之外**的私有目录（脚本无法可靠判断 Web 根，由运维自己选好）。

## 2. 定时任务（由灵月 / dsh 在主机侧落地，豆不碰线上运维）

1. 把 `backup.php` 放到**不能通过公网访问的位置**（或任何位置但确保它只能 CLI 运行——脚本已强制 CLI），例如主机私有目录 `/private/zhuoshao-backup/backup.php`。
2. 手动跑一次确认：

```bash
php /私有路径/backup.php --db=/站点/zhuoshao/data/zhuoshao.sqlite --out=/私有路径/源勺备份 --keep=30
```

   - 也可用环境变量：`ZS_BACKUP_DIR=/私有路径/源勺备份`，`--db` 省略时脚本会按 `server/` 的目录结构自动找 `zhuoshao/data/zhuoshao.sqlite`。
   - 看到 `OK 备份完成` 且 `integrity_check=ok`、`users=…` 数字合理即可。

3. 加每日定时（主机支持 cron 时）：

```cron
15 3 * * * /usr/bin/php /私有路径/backup.php --db=/站点/zhuoshao/data/zhuoshao.sqlite --out=/私有路径/源勺备份 --keep=30 >> /私有路径/backup.log 2>&1
```

   - 主机没有 cron（免费虚拟主机常见）：用主机面板的「计划任务 / Cron Jobs」配同样的命令；或由 dsh 每天定时触发一次。**待灵月确认主机是否支持定时任务**。
4. 频率建议：每日 1 次足够（用户量小、数据变更低频）；保留 7–30 份。重大操作（升级服务端、清理数据）前手动加跑一次。

## 3. 恢复演练（建议上线前做一次，之后每季度一次）

恢复演练在**临时目录**做，不碰线上库：

```bash
# 1) 选一份备份，复制到临时路径
cp /私有路径/源勺备份/zhuoshao-20261221-031500.sqlite /tmp/zhuoshao-restore-test.sqlite

# 2) 完整性检查（有 sqlite3 时）
sqlite3 /tmp/zhuoshao-restore-test.sqlite "PRAGMA integrity_check; SELECT COUNT(*) FROM users; SELECT COUNT(*) FROM tokens; SELECT COUNT(*) FROM sync;"

# 没有 sqlite3 时用 PHP：
php -r '$p=new PDO("sqlite:/tmp/zhuoshao-restore-test.sqlite"); echo $p->query("PRAGMA integrity_check")->fetchColumn(),"\n"; foreach(["users","tokens","sync"] as $t) echo $t,"=",$p->query("SELECT COUNT(*) FROM $t")->fetchColumn()," "; echo "\n";'
```

输出应为 `ok`，各表计数与备份时打印的数字一致（`tokens` 会随后续登录/退出增减，`users` / `sync` 不应无解释减少）。

真实恢复步骤（仅在主库损坏/误删时执行）：

1. 再跑一次 `backup.php` 留一份"事故现场"备份（若主库还能读）。
2. 把主库文件改名留档：`mv zhuoshao.sqlite zhuoshao.sqlite.broken-$(date +%Y%m%d-%H%M%S)`；如存在 `zhuoshao.sqlite-wal` / `-shm` 一并移走。
3. 拷入选定的备份：`cp /私有路径/源勺备份/zhuoshao-<时间>.sqlite zhuoshao/data/zhuoshao.sqlite`，权限保持 Web 进程可写（一般 0640 / 0660，按主机要求）。
4. 校验：`GET https://hls.gt.tc/zhuoshao/api/tts.php?probe=1` 应为 `{"ok":true,...}`；用一个测试账号登录、`me`、`sync` GET 应正常；`users`/`sync` 计数与备份一致。
5. 注意恢复后：备份时间点之后新注册的账号、同步的变更、新发的令牌会丢失；已退出/过期的旧令牌是否还能用在备份里——按备份时间点为准。恢复后请通知受影响用户重新登录（如需）。
6. 恢复完成后，确认 `zhuoshao/data/.htaccess` 仍在（防止 SQLite 被外网下载）。

## 4. 限制与注意

- 备份只覆盖 SQLite（账号 + 同步快照）；服务器上的 `api/*.php` 源码在 GitHub 仓库 `server/`，无需随库备份（建议与仓库同步留一份 tag 快照）。
- 备份文件包含用户名、邮箱、bcrypt 哈希、同步数据，属敏感数据：存私有目录、权限 600、不要放进 Git、不要发到聊天工具。
- `VACUUM INTO` 得到的是包含已提交事务的一致快照（无论主库用 rollback journal 还是 WAL 模式）；如遇 `database is locked`，脚本已设 8 秒 busy_timeout，稍后重试即可。