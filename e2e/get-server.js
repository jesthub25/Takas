// Kullanim: node get-server.js <paper|purpur|spigot> <surum> <hedef.jar>
const fs = require('fs')
const [, , type, version, out] = process.argv
const headers = { 'User-Agent': 'takas-e2e/1.0 (https://github.com/jesthub25/Takas)' }

async function main () {
  if (type === 'spigot') {
    // Spigot hazir dagitilmaz: resmi BuildTools ile derlenir
    const { execFileSync } = require('child_process')
    fs.mkdirSync('buildtools', { recursive: true })
    const r = await fetch('https://hub.spigotmc.org/jenkins/job/BuildTools/lastSuccessfulBuild/artifact/target/BuildTools.jar', { headers })
    if (!r.ok) throw new Error('BuildTools ' + r.status)
    fs.writeFileSync('buildtools/BuildTools.jar', Buffer.from(await r.arrayBuffer()))
    execFileSync('java', ['-jar', 'BuildTools.jar', '--rev', version], { cwd: 'buildtools', stdio: 'ignore' })
    fs.copyFileSync(`buildtools/spigot-${version}.jar`, out)
    console.log('derlendi: spigot', version)
    return
  }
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
