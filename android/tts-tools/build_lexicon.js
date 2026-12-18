/**
 * 掌勺语音词表构建：给 Matcha 中文模型补一份"厨房词表"。
 *
 * 为什么要这一步：matcha-icefall-zh-baker 自带 lexicon 是通用词表（66375 条），
 * 菜谱里的"焯水、爆香、收汁、郫县豆瓣"查不到时会退化成逐字读，多音字容易读错。
 * 这里把 index.html 里的全部中文文本切词，挑出词典里没有的词，用 pinyin-pro 生成注音后追加。
 *
 * 用法（在掌勺根目录执行，需要 stress/node_modules 里的 pinyin-pro 与 segmentit）：
 *   node android/tts-tools/build_lexicon.js
 *
 * 输入： lexicon.base.txt（模型原版词表）、tokens.txt（音素集）
 * 输出： android/assets/tts2/lexicon.txt（原版 + 补充词条，随 APK 打包）
 */
const fs = require('fs');
const path = require('path');

const ROOT = path.resolve(__dirname, '..', '..');
const BASE = path.join(__dirname, 'lexicon.base.txt');
const TOK = path.join(__dirname, 'tokens.txt');
const OUT = path.join(ROOT, 'android', 'assets', 'tts2', 'lexicon.txt');
const HTML = path.join(ROOT, 'index.html');

const { pinyin } = require(path.join(ROOT, 'stress/node_modules/pinyin-pro'));
const { Segment, useDefault } = require(path.join(ROOT, 'stress/node_modules/segmentit'));
const seg = useDefault(new Segment());

// 1. 原版词表与音素集
const baseLines = fs.readFileSync(BASE, 'utf8').split(/\r?\n/).filter(Boolean);
const words = new Set();
for (const line of baseLines) {
  const w = line.split(/\s+/)[0];
  if (w) words.add(w);
}
const tokens = new Set(
  fs.readFileSync(TOK, 'utf8').split(/\r?\n/).filter(Boolean).map(l => l.split(/\s+/)[0])
);

// 2. 从页面里抓中文文本并切词
const html = fs.readFileSync(HTML, 'utf8');
const runs = html.match(/[\u4e00-\u9fa5]{2,}/g) || [];
const cand = new Map();
for (const r of runs) {
  let parts;
  try {
    parts = seg.doSegment(r).map(x => x.w);
  } catch (e) {
    continue;
  }
  for (const w of parts) {
    if (!/^[\u4e00-\u9fa5]{2,5}$/.test(w)) continue;
    if (words.has(w)) continue;
    cand.set(w, (cand.get(w) || 0) + 1);
  }
}

// 3. 厨房高频词兜底（页面里出现频次低但读音要紧的）
const EXTRA = `焯水 爆香 收汁 勾芡 上色 入味 断生 走油 滑锅 热锅凉油 大火 中火 小火 文火 武火 汆水 过油 撇沫 撇去浮沫
老抽 生抽 蚝油 料酒 黄酒 花雕 米醋 陈醋 香醋 白胡椒粉 五香粉 十三香 花椒粉 辣椒面 郫县豆瓣 豆豉 腐乳 甜面酱 黄豆酱
冰糖 白砂糖 绵白糖 红糖 蜂蜜 淀粉 生粉 玉米淀粉 红薯淀粉 面粉 糯米粉 高汤 清汤 葱姜蒜 葱段 姜片 蒜瓣 蒜末 姜末 葱花
五花肉 里脊肉 梅花肉 前腿肉 后腿肉 牛腩 牛腱 鸡腿肉 鸡胸肉 排骨 肋排 猪蹄 猪肝 腰花 肥肠 培根 腊肉 火腿 咸肉
土豆 茄子 豆角 青椒 尖椒 线椒 小米椒 杭椒 西兰花 花菜 白菜 娃娃菜 生菜 油麦菜 菠菜 芹菜 韭菜 蒜苗 蒜薹 香葱 香菜
香菇 口蘑 金针菇 杏鲍菇 木耳 银耳 黄花菜 海带 紫菜 粉丝 粉条 米粉 河粉 宽粉 手擀面 挂面 刀削面 馄饨皮 饺子皮
豆腐 老豆腐 嫩豆腐 内酯豆腐 豆干 腐竹 豆皮 千张 皮蛋 咸蛋 鸡蛋 蛋清 蛋黄 蛋液 全蛋液
鲈鱼 草鱼 鲫鱼 带鱼 黄鱼 虾仁 基围虾 小龙虾 花蛤 蛤蜊 鱿鱼 扇贝 蛏子
做菜 下锅 起锅 出锅 装盘 摆盘 焖煮 慢炖 收干 翻面 切片 切块 切丝 切丁 切段 拍碎 剁碎 碾碎 腌制 码味 去腥 提鲜 增香`;
for (const w of EXTRA.split(/\s+/).filter(Boolean)) if (!words.has(w)) cand.set(w, 99);

// 4. 生成注音；轻声（第 0 声）在 tokens 里不带数字，ü 写作 v
const added = [];
const skipped = [];
for (const [w] of cand) {
  const arr = pinyin(w, { toneType: 'num', type: 'array' });
  if (!arr || arr.length !== w.length) { skipped.push(w); continue; }
  const ph = arr.map(p => String(p).replace(/ü/g, 'v').replace(/u:/g, 'v').toLowerCase().replace(/0$/, ''));
  if (!ph.every(p => tokens.has(p))) { skipped.push(w + '(' + ph.join(' ') + ')'); continue; }
  added.push(w + ' ' + ph.join(' '));
}

const seen = new Set();
const uniq = [];
for (const line of added) {
  const w = line.split(/\s+/)[0];
  if (seen.has(w)) continue;
  seen.add(w);
  uniq.push(line);
}

fs.writeFileSync(OUT, baseLines.join('\n') + '\n' + uniq.join('\n') + '\n', 'utf8');
console.log('基础词条', baseLines.length, '新增', uniq.length, '跳过', skipped.length, '->', OUT);