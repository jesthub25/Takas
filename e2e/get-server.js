// Kullanim: node get-server.js <paper|purpur> <surum> <hedef.jar>
const fs = require('fs')
const [, , type, version, out] = process.argv
const headers = { 'User-Agent': 'takas-e2e/1.0 (https://github.com/jesthub25/Takas)' }

async function main () {
  let url
  if (type === 'purpur') {
    url = `https://api.purpurmc.org/v2/purpur/${version}/latest/download`
  } else {
    const r = await fetch(`https://fill.papermc.io/v3/projects/paper/versions/${version}/builds/latest`, { headers })
    if (!r.ok) throw new Error('Paper API ' + r.status)
    url = (await r.json()).downloads['server:default'].url
  }
  const res = await fetch(url, { headers })
  if (!res.ok) throw new Error('Indirme hatasi ' + res.status + ' ' + url)
  fs.writeFileSync(out, Buffer.from(await res.arrayBuffer()))
  console.log('indirildi:', url, fs.statSync(out).size)
}
main().catch(e => { console.error(e); process.exit(1) })
