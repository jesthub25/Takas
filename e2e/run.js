// Gercek sunucuda uctan uca test.
// Kullanim: node run.js <server.jar> <plugin.jar> <mc surumu> [java]
// Item sayimlari istemciye degil, sunucu konsoluna ("clear <oyuncu> <item> 0") sorulur.
const fs = require('fs')
const path = require('path')
const { spawn } = require('child_process')
const mineflayer = require('mineflayer')

const [, , serverJar, pluginJar, version, java = 'java'] = process.argv
const dir = path.resolve('server-run')
const PORT = 25599
const sleep = ms => new Promise(resolve => setTimeout(resolve, ms))

const S = { ACCEPT: 48, CANCEL: 45, CLOCK: 49, STATUS: 50, L: 9, R: 15 }
const BUTTONS = ['oak_sign', 'barrier', 'lime_wool', 'yellow_wool', 'red_wool', 'green_wool', 'paper', 'clock', 'book', 'arrow', 'player_head']

// ── Sunucu ────────────────────────────────────────────────────────────
let proc
let log = ''
const strip = s => s.replace(/\x1b\[[0-9;?]*[a-zA-Z]/g, '').replace(/\r/g, '')

function prepare () {
  fs.rmSync(dir, { recursive: true, force: true })
  fs.mkdirSync(path.join(dir, 'plugins', 'TradePlugin'), { recursive: true })
  fs.copyFileSync(pluginJar, path.join(dir, 'plugins', 'TradePlugin.jar'))
  // Bilerek eksik config: eksik anahtarlarda eklenti varsayilana dusmeli
  fs.writeFileSync(path.join(dir, 'plugins', 'TradePlugin', 'config.yml'),
    'trade:\n  max-distance: 15\n  countdown-seconds: 2\n  request-cooldown-seconds: 0\nmessages:\n  prefix: "&8[&6OZEL&8] "\n')
  fs.writeFileSync(path.join(dir, 'eula.txt'), 'eula=true\n')
  fs.writeFileSync(path.join(dir, 'bukkit.yml'), 'settings:\n  allow-end: false\n  connection-throttle: -1\n')
  fs.writeFileSync(path.join(dir, 'server.properties'), [
    'online-mode=false', 'enforce-secure-profile=false', `server-port=${PORT}`, 'level-type=flat',
    'generate-structures=false', 'allow-nether=false', 'difficulty=peaceful', 'gamemode=survival',
    'spawn-protection=0', 'view-distance=3', 'simulation-distance=3', 'max-tick-time=-1',
    'spawn-monsters=false', 'spawn-animals=false', 'allow-flight=true', ''].join('\n'))
}

function startServer () {
  proc = spawn(java, ['-Xmx2G', '-Dterminal.jline=false', '-Dterminal.ansi=false', '-Dfile.encoding=UTF-8',
    '-DPaper.IgnoreJavaVersion=true', '-jar', path.resolve(serverJar), 'nogui'], { cwd: dir })
  const onData = d => { log += strip(d.toString('utf8')) }
  proc.stdout.on('data', onData)
  proc.stderr.on('data', onData)
  proc.on('exit', c => { log += `\n[exit ${c}]\n`; proc = null })
  return waitLog(/Done \(/, 0, 400000)
}

async function waitLog (re, from, timeout = 5000) {
  const end = Date.now() + timeout
  for (;;) {
    const m = log.slice(from).match(re)
    if (m) return m
    if (!proc) throw new Error('sunucu kapandi')
    if (Date.now() > end) throw new Error('log zaman asimi: ' + re)
    await sleep(25)
  }
}
const con = line => proc.stdin.write(line + '\n')
async function ask (line, re, timeout) {
  const from = log.length
  con(line)
  return waitLog(re, from, timeout)
}
async function count (name, item) {
  const m = await ask(`clear ${name} ${item} 0`, /Found (\d+) matching items?|No items were found on player|No player was found/, 6000)
  return m[1] ? Number(m[1]) : 0
}
async function total (item) { return (await count('Ali', item)) + (await count('Veli', item)) }
async function stopServer () {
  if (!proc) return
  con('stop')
  const end = Date.now() + 60000
  while (proc && Date.now() < end) await sleep(100)
  if (proc) { proc.kill('SIGKILL'); throw new Error('sunucu kapanmadi') }
}

// ── Bot ───────────────────────────────────────────────────────────────
class P {
  constructor (name) { this.name = name; this.msgs = []; this.n = 1 }

  async join () {
    const bot = this.bot = mineflayer.createBot({
      host: '127.0.0.1', port: PORT, username: this.name, auth: 'offline', version, viewDistance: 'tiny'
    })
    bot.on('messagestr', m => this.msgs.push(m))
    bot.on('error', e => console.log(`  [${this.name}] bot hatasi:`, e.message))
    bot.on('kicked', r => console.log(`  [${this.name}] atildi:`, JSON.stringify(r).slice(0, 300)))
    await new Promise((resolve, reject) => {
      const t = setTimeout(() => reject(new Error(this.name + ' giremedi')), 60000)
      bot.once('spawn', () => { clearTimeout(t); resolve() })
    })
    await sleep(700)
  }

  async quit () { this.bot.quit(); await sleep(900) }
  say (m) { this.bot.chat(m) }
  get win () { return this.bot.currentWindow }
  item (slot) { const i = this.win && this.win.slots[slot]; return i ? i.name : null }

  // Ham tiklama: tahmin gondermeden, sunucu her zaman dogru durumu geri yollar
  click (slot, button = 0, mode = 0) {
    const w = this.win
    if (!w) return
    const c = this.bot._client
    if (this.bot.supportFeature('stateIdUsed')) {
      const empty = this.bot.supportFeature('stateIdUsed') && emptyItem(this.bot)
      c.write('window_click', { windowId: w.id, stateId: -1, slot, mouseButton: button, mode, changedSlots: [], cursorItem: empty })
    } else {
      this.n = this.n % 30000 + 1
      c.write('window_click', { windowId: w.id, slot, mouseButton: button, action: this.n, mode, item: { present: true, itemId: 1, itemCount: 63, nbtData: undefined } })
    }
  }

  close () {
    if (!this.win) return
    this.bot._client.write('close_window', { windowId: this.win.id })
    this.bot.currentWindow = null
  }

  // Oyuncu envanterindeki itemin acik menudeki ham slotu
  find (name) {
    const s = this.win.slots
    for (let i = 54; i < 90; i++) if (s[i] && s[i].name === name) return i
    return -1
  }

  // Tek tek (shift + tik) item koy
  async offer (name) {
    const s = this.find(name)
    if (s < 0) throw new Error(`${this.name} envanterinde ${name} yok`)
    this.click(s, 0, 1)
    await sleep(250)
  }

  async waitMsg (re, timeout = 4000) {
    const end = Date.now() + timeout
    for (;;) {
      if (this.msgs.some(m => re.test(m))) return
      if (Date.now() > end) throw new Error(`${this.name}: mesaj gelmedi ${re} | son: ${this.msgs.slice(-4).join(' / ')}`)
      await sleep(30)
    }
  }
}
function emptyItem (bot) {
  const Item = require('prismarine-item')(bot.registry)
  return Item.toNotch(null)
}

const ali = new P('Ali')
const veli = new P('Veli')

async function until (fn, what, timeout = 5000) {
  const end = Date.now() + timeout
  while (!fn()) {
    if (Date.now() > end) throw new Error('beklenen olmadi: ' + what)
    await sleep(30)
  }
}
function eq (a, b, what) { if (a !== b) throw new Error(`${what}: beklenen ${b}, gelen ${a}`) }

async function reset () {
  ali.close(); veli.close()
  await sleep(300)
  con('kill @e[type=item]')
  for (const n of ['Ali', 'Veli']) { con(`clear ${n}`); con(`gamemode survival ${n}`) }
  con('tp Ali 0 -60 0'); con('tp Veli 1 -60 0')
  if (/^1\.1[67]/.test(version)) { con('tp Ali 0 4 0'); con('tp Veli 1 4 0') }
  await sleep(500)
  ali.msgs.length = 0; veli.msgs.length = 0
}
async function openTrade () {
  ali.say('/trade Veli')
  await veli.waitMsg(/takas isteği gönderdi/)
  veli.say('/tradereply accept')
  await until(() => ali.win && veli.win, 'takas menusu acilmasi')
  await sleep(300)
}
// /reload; yeni Paper surumlerinde kaldirildigi icin orada tam yeniden baslatma
async function reloadServer () {
  const m = await ask('reload confirm', /Reload complete|Incorrect argument|Unknown( or incomplete)? command/i, 60000)
  if (/complete$/i.test(m[0])) return sleep(1200)
  await restart()
}
async function restart () {
  await stopServer(); await sleep(500)
  log += '\n=== YENIDEN BASLATMA ===\n'
  const from = log.length
  startServer().catch(() => {})
  await waitLog(/Done \(/, from, 200000)
  await ali.join(); await veli.join()
}
async function give (n, item, c) { con(`give ${n} ${item} ${c}`); await sleep(200) }

// ── Senaryolar ────────────────────────────────────────────────────────
const cfgFile = path.join(dir, 'plugins', 'TradePlugin', 'config.yml')
const tests = {
  async 'eski config korunur, eksik ayarlar eklenir, bozuk config silinmez' () {
    const c = fs.readFileSync(cfgFile, 'utf8')
    for (const part of ['OZEL', 'countdown-seconds: 2', 'require-inventory-space: true', 'keep-days: 0', 'no-space:']) {
      if (!c.includes(part)) throw new Error('config icinde yok: ' + part)
    }
    fs.writeFileSync(cfgFile, c + '\n  bozuk: "kapanmamis\n')
    ali.say('/trade reload'); await ali.waitMsg(/OZEL.*eski ayarlar korundu/)
    if (!fs.readFileSync(cfgFile, 'utf8').includes('kapanmamis')) throw new Error('bozuk config ezildi')
    fs.writeFileSync(cfgFile, c)
    ali.say('/trade reload'); await ali.waitMsg(/OZEL.*yeniden yüklendi/)
  },
  async 'normal takas tamamlanir, menude cam yok' () {
    await give('Ali', 'diamond', 5); await give('Veli', 'emerald', 3)
    await openTrade()
    const glass = [...ali.win.slots, ...veli.win.slots].filter(i => i && /glass/.test(i.name)).length
    eq(glass, 0, 'cam sayisi')
    await ali.offer('diamond'); await veli.offer('emerald')
    eq(veli.item(S.R), 'diamond', 'Veli karsi itemi goruyor')
    eq(ali.item(S.R), 'emerald', 'Ali karsi itemi goruyor')
    ali.click(S.ACCEPT); await sleep(150); veli.click(S.ACCEPT)
    await until(() => !ali.win && !veli.win, 'takasin bitmesi', 6000)
    await sleep(200)
    eq(await count('Ali', 'emerald'), 3, 'Ali zumrut'); eq(await count('Veli', 'diamond'), 5, 'Veli elmas')
    eq(await count('Ali', 'diamond'), 0, 'Ali elmas'); eq(await count('Veli', 'emerald'), 0, 'Veli zumrut')
  },
  async 'takas gecmisi ve detay acilir, item alinamaz' () {
    ali.say('/tradelog')
    await until(() => ali.win && ali.item(0) === 'book', 'gecmis menusu')
    ali.click(0); await until(() => ali.item(9) === 'diamond' && ali.item(15) === 'emerald', 'detay menusu')
    ali.click(9); await sleep(100); ali.click(9, 0, 1); await sleep(100); ali.click(15, 2, 2); await sleep(150)
    ali.click(49); await until(() => ali.item(0) === 'book', 'geri donus')
    ali.close(); await sleep(200)
    eq(await count('Ali', 'diamond'), 0, 'detaydan calinan elmas'); eq(await count('Ali', 'emerald'), 0, 'detaydan calinan zumrut')
  },
  async 'karsi tarafin itemi alinamaz' () {
    await give('Ali', 'diamond', 5); await give('Veli', 'diamond', 1)
    await openTrade(); await ali.offer('diamond')
    veli.click(S.R); await sleep(100)
    veli.click(S.R, 0, 1); await sleep(100)
    veli.click(S.R, 0, 2); await sleep(100)
    veli.click(S.R, 40, 2); await sleep(100)
    veli.click(veli.find('diamond')); await sleep(100)
    veli.click(60, 0, 6); await sleep(100)
    veli.click(-999, 0, 5); veli.click(S.R, 1, 5); veli.click(S.R + 1, 1, 5); veli.click(-999, 2, 5); await sleep(150)
    veli.click(60); await sleep(100)
    veli.close(); await sleep(400)
    eq(await count('Ali', 'diamond'), 5, 'Ali elmas'); eq(await count('Veli', 'diamond'), 1, 'Veli elmas')
  },
  async 'menu kapaninca itemler geri gelir' () {
    await give('Ali', 'diamond', 5); await give('Veli', 'emerald', 3)
    await openTrade(); await ali.offer('diamond'); await veli.offer('emerald')
    veli.close(); await sleep(500)
    eq(!!ali.win, false, 'Ali menusu acik')
    eq(await count('Ali', 'diamond'), 5, 'Ali elmas'); eq(await count('Veli', 'emerald'), 3, 'Veli zumrut')
  },
  async 'iptal butonu itemleri geri verir' () {
    await give('Ali', 'diamond', 5)
    await openTrade(); await ali.offer('diamond')
    ali.click(S.CANCEL); await until(() => !ali.win && !veli.win, 'iptal')
    await sleep(200); eq(await count('Ali', 'diamond'), 5, 'Ali elmas')
  },
  async 'imlecteki item iptalde kopyalanmaz' () {
    await give('Ali', 'diamond', 5)
    await openTrade(); await ali.offer('diamond')
    ali.click(S.L); ali.click(S.CANCEL); await sleep(600)
    eq(await total('diamond'), 5, 'toplam elmas')
  },
  async 'cikan oyuncunun itemleri kaybolmaz' () {
    await give('Ali', 'diamond', 5); await give('Veli', 'emerald', 3)
    await openTrade(); await ali.offer('diamond'); await veli.offer('emerald')
    await ali.quit(); eq(await count('Veli', 'emerald'), 3, 'Veli zumrut')
    await ali.join(); eq(await count('Ali', 'diamond'), 5, 'Ali elmas')
  },
  async 'takas sirasinda olen oyuncunun itemleri kaybolmaz' () {
    await give('Ali', 'diamond', 5); await give('Veli', 'emerald', 3)
    await openTrade(); await ali.offer('diamond'); await veli.offer('emerald')
    // Itemler yere rastgele sacilir: 6 kez dene, her seferinde yerdekileri Veli'nin ustune topla
    for (let i = 1; i <= 6; i++) {
      con('kill Ali'); await sleep(1500)
      for (let k = 0; k < 6 && await total('diamond') !== 5; k++) { con('tp @e[type=item] Veli'); await sleep(700) }
      eq(await total('diamond'), 5, `${i}. olum: toplam elmas`); eq(await count('Veli', 'emerald'), 3, 'Veli zumrut')
      if (i === 6) break
      await reset()
      await give('Ali', 'diamond', 5); await give('Veli', 'emerald', 3)
      await openTrade(); await ali.offer('diamond'); await veli.offer('emerald')
    }
  },
  async 'olum + keepInventory: itemler envantere doner' () {
    con('gamerule keepInventory true'); con('gamerule keep_inventory true')
    try {
      await give('Ali', 'diamond', 5)
      await openTrade(); await ali.offer('diamond')
      con('kill Ali'); await sleep(2000)
      eq(await count('Ali', 'diamond'), 5, 'Ali elmas')
    } finally { con('gamerule keepInventory false'); con('gamerule keep_inventory false') }
  },
  async 'geri sayimda item cekilemez, onay butonu durdurur' () {
    await give('Ali', 'diamond', 5)
    await openTrade(); await ali.offer('diamond')
    ali.click(S.ACCEPT); await sleep(150); veli.click(S.ACCEPT); await sleep(200)
    eq(ali.item(S.CLOCK), 'clock', 'geri sayim ikonu')
    ali.click(S.L, 0, 1); await sleep(150)
    veli.click(S.ACCEPT); await sleep(2600)
    eq(!!ali.win && !!veli.win, true, 'menu acik kalmali')
    ali.close(); await sleep(400)
    eq(await count('Ali', 'diamond'), 5, 'Ali elmas')
  },
  async 'ayni tikte item cekip onaylama (dolandirma) islemez' () {
    await give('Ali', 'diamond', 5); await give('Veli', 'emerald', 3)
    await openTrade(); await ali.offer('diamond'); await veli.offer('emerald')
    veli.click(S.ACCEPT); await sleep(200)
    ali.click(S.L, 0, 1); ali.click(S.ACCEPT)
    await sleep(3000)
    ali.close(); veli.close(); await sleep(400)
    eq(await count('Veli', 'emerald'), 3, 'Veli zumrut'); eq(await count('Ali', 'diamond'), 5, 'Ali elmas')
  },
  async 'bos takas tamamlanmaz' () {
    await openTrade()
    ali.click(S.ACCEPT); await sleep(150); veli.click(S.ACCEPT); await sleep(3000)
    eq(!!ali.win && !!veli.win, true, 'menu acik kalmali')
  },
  async 'envanteri dolu oyuncuya item yere dusmez' () {
    await give('Ali', 'diamond', 5); con('give Veli dirt 2304'); await sleep(500)
    await openTrade(); await ali.offer('diamond')
    ali.click(S.ACCEPT); await sleep(150); veli.click(S.ACCEPT); await sleep(3000)
    ali.close(); veli.close(); await sleep(300)
    eq(await count('Ali', 'diamond'), 5, 'Ali elmas'); eq(await count('Veli', 'dirt'), 2304, 'Veli toprak')
  },
  async 'karsilikli istek takasi baslatir' () {
    ali.say('/trade Veli'); await veli.waitMsg(/takas isteği gönderdi/)
    veli.say('/trade Ali'); await until(() => ali.win && veli.win, 'menu acilmasi', 3000)
  },
  async 'shift+tik yarim yigini tamamlar' () {
    await give('Ali', 'diamond', 10)
    await openTrade(); await ali.offer('diamond')
    await give('Ali', 'diamond', 20); await ali.offer('diamond')
    eq(ali.win.slots[S.L].count, 30, 'yigin'); eq(ali.item(S.L + 1), null, 'ikinci slot')
  },
  async 'rastgele 900 tiklama: kopya yok, kayip yok, buton calinamaz' () {
    await give('Ali', 'diamond', 40); await give('Ali', 'iron_ingot', 17); await give('Veli', 'emerald', 33); await give('Veli', 'diamond', 9)
    const left = [9, 10, 11, 18, 19, 20, 27, 28, 29]
    const rnd = a => a[Math.floor(Math.random() * a.length)]
    const slot = () => rnd([() => rnd(left), () => 54 + Math.floor(Math.random() * 36), () => Math.floor(Math.random() * 54), () => S.ACCEPT])()
    for (let i = 0; i < 300; i++) {
      if (!ali.win || !veli.win) { await sleep(300); ali.close(); veli.close(); await sleep(250); ali.msgs.length = 0; veli.msgs.length = 0; await openTrade() }
      const p = rnd([ali, veli])
      for (let k = 0; k < 3; k++) {
        const r = Math.random()
        if (r < 0.45) p.click(slot(), rnd([0, 1]), 0)
        else if (r < 0.7) p.click(slot(), rnd([0, 1]), 1)
        else if (r < 0.82) p.click(slot(), rnd([0, 1, 5, 8, 40]), 2)
        else if (r < 0.9) p.click(slot(), 0, 6)
        else { p.click(-999, 0, 5); p.click(slot(), 1, 5); p.click(slot(), 1, 5); p.click(-999, 2, 5); k++ }
      }
      await sleep(75)
    }
    ali.close(); veli.close(); await sleep(700)
    eq(await total('diamond'), 49, 'toplam elmas'); eq(await total('emerald'), 33, 'toplam zumrut'); eq(await total('iron_ingot'), 17, 'toplam demir')
    for (const b of BUTTONS) eq(await total(b), 0, 'calinan buton ' + b)
  },
  async 'eklenti yenilenince itemler geri gelir, toggle ve gecmis korunur' () {
    await give('Ali', 'diamond', 5)
    await openTrade(); await ali.offer('diamond')
    await reloadServer()
    eq(await count('Ali', 'diamond'), 5, 'Ali elmas')
    veli.msgs.length = 0; veli.say('/trade toggle'); await veli.waitMsg(/KAPALI/)
    await reloadServer()
    ali.msgs.length = 0; ali.say('/trade Veli'); await ali.waitMsg(/kapatmış/)
    veli.say('/trade toggle'); await veli.waitMsg(/AÇIK/)
    ali.say('/tradelog Veli'); await until(() => ali.win && ali.item(0) === 'book', 'gecmis')
  },
  async 'sunucu kapanirken acik takasin itemleri kaydedilir' () {
    await give('Ali', 'diamond', 5); await give('Veli', 'emerald', 3)
    await openTrade(); await ali.offer('diamond'); await veli.offer('emerald')
    await restart()
    eq(await count('Ali', 'diamond'), 5, 'Ali elmas'); eq(await count('Veli', 'emerald'), 3, 'Veli zumrut')
  }
}

async function main () {
  prepare()
  await startServer()
  console.log('Sunucu:', (log.match(/This server is running .*/) || ['?'])[0])
  await ali.join(); await veli.join()
  con('op Ali'); await sleep(300)
  const only = process.env.ONLY
  let bad = 0
  for (const [name, fn] of Object.entries(tests)) {
    if (only && !name.includes(only)) continue
    const from = log.length
    try {
      await reset()
      await fn()
      console.log('GECTI ', name)
    } catch (e) {
      bad++
      console.log('KALDI ', name, '->', e.message)
      console.log(log.slice(from).split('\n').slice(-60).map(l => '    | ' + l).join('\n'))
      if (!proc) break
      for (const p of [ali, veli]) if (!p.bot || p.bot._client.ended) await p.join().catch(() => {})
    }
  }
  // Eklentiden gelen hata var mi?
  const lines = log.split('\n')
  const err = lines.filter(l => !/config\.yml okunamad/.test(l) && /at (TradePlugin.*\/\/)?com\.tradeplugin|Could not pass event .* TradePlugin|TradePlugin.*(Exception|Error)|(ERROR|SEVERE)\]?.*\[TradePlugin\]/.test(l))
  if (err.length) { bad++; console.log('KALDI  konsolda eklenti hatasi:\n' + err.slice(0, 15).join('\n')) } else console.log('GECTI  konsolda eklenti hatasi yok')
  console.log('--- eklenti konsol ciktisi'); console.log(lines.filter(l => /\[TradePlugin\]/.test(l)).slice(0, 12).join('\n'))
  if (bad) { console.log('--- son log'); console.log(lines.slice(-40).join('\n')) }
  await stopServer().catch(e => { bad++; console.log(e.message) })
  console.log(bad ? `SONUC: ${bad} SORUN` : 'SONUC: HEPSI GECTI')
  process.exit(bad ? 1 : 0)
}
process.on('unhandledRejection', e => console.log('  bot ic hatasi:', e && e.message))
process.on('uncaughtException', e => console.log('  bot ic hatasi:', e && e.message))
main().catch(e => { console.log('COKTU', e.message); console.log(log.slice(-6000)); if (proc) proc.kill('SIGKILL'); process.exit(1) })
