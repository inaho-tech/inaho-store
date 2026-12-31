import test from 'node:test'
import assert from 'node:assert/strict'
import { readFileSync } from 'node:fs'
import { generate, apkInfo } from '../scripts/catalog.mjs'

const config = JSON.parse(readFileSync('apps.json'))
test('notices retain account, payment, liability and rights-holder information', async () => {
  const catalog = await generate(config, async () => [])
  const notices = Object.fromEntries(catalog.apps.map(app => [app.name, app.disclaimer]))
  for (const heading of ['非公式アプリについて', 'アカウントと利用規約', '投稿の保存と利用', '支援と決済', '動作と責任の範囲']) {
    assert.ok(notices.PipiBox.includes(heading))
  }
  assert.match(notices.PipiBox, /削除しても支援は解約されません/)
  assert.match(notices.PipiBox, /故意・重過失.*免除・制限するものではありません/)
  assert.match(notices.TunerYou, /適用される法律/)
  assert.ok(notices.TunerYou.includes('https://github.com/inaho-tech/TunerYou/issues'))
  assert.match(notices['Kosen+'], /Microsoftアカウントのパスワード/)
})
test('all app descriptions survive catalog generation', async () => {
  const catalog = await generate(config, async () => [])
  for (const [i, entry] of catalog.apps.entries()) {
    assert.equal(entry.summary, config.apps[i].summary)
    assert.equal(entry.shortSummary, config.apps[i].shortSummary)
    assert.ok(entry.shortSummary?.trim() && !/[\r\n]/.test(entry.shortSummary))
    assert.deepEqual(entry.features, config.apps[i].features)
    assert.equal(entry.disclaimer, config.apps[i].disclaimer)
    assert.ok(entry.features.length && entry.disclaimer.trim())
  }
})
const app = config.apps.find(a => a.name === 'PipiBox')
const asset = name => ({
  name, id: 123, state: 'uploaded', size: 3, digest: 'sha256:' + 'a'.repeat(64),
  browser_download_url: 'https://github.com/' + app.repository + '/releases/download/v1/' + name
})
const release = (day, prerelease = false) => ({
  tag_name: 'v1.0.' + day, published_at: '2026-01-0' + day + 'T00:00:00Z',
  prerelease, body: '## テスト', assets: [asset('PipiBox-release.apk')]
})
const run = async (rows, options = {}) => (await generate({
  schemaVersion: 1, apps: [{...app,...options}]
}, () => rows)).apps[0]

test('all registered apps may have empty histories', async () => {
  const result = await generate(config, () => [])
  assert.equal(result.apps.length, config.apps.length)
  assert.ok(result.apps.every(a => a.latestStableTag === null && !a.releases.length))
})

test('publication order, channel limits, drafts and non-APK releases', async () => {
  const rows = [1,2,3,4,5,6].map(day => release(day))
  rows.push(release(7,true), {...release(8),draft:true}, {...release(9),assets:[asset('PipiBox-release.ipa')]})
  const result = await run(rows)
  assert.equal(result.latestStableTag, 'v1.0.6')
  assert.equal(result.latestPrereleaseTag, 'v1.0.7')
  assert.equal(result.releases.length, 6)
  assert.equal(result.releases[0].versionName, '1.0.7')
  assert.equal(result.releases[0].apks[0].assetId, 123)
  assert.equal(result.releases[0].notesMarkdown, '## テスト')
  assert.equal((await run(rows,{allowPrerelease:false})).latestPrereleaseTag, null)
})

test('ABI labels, priority and old names', async () => {
  const assets = ['PixBox-1.apk','PipiBox-debug.apk','PipiBox-unsigned.apk',
    'PipiBox-1-arm64-v8a.apk','PipiBox-x86_64-release.apk','PipiBox-1.apk'].map(asset)
  const result = await run([{...release(1),assets}])
  assert.deepEqual(result.releases[0].apks.map(a=>a.abi), ['arm64-v8a','x86_64','universal'])
  assert.equal((await run([{...release(1),assets:assets.slice(0,1)}])).releases.length,1)
  await assert.rejects(run([{...release(1),assets:[...assets,asset('PipiBox-2.apk')]}]), /Ambiguous/)
})

test('streaming SHA-256 fallback and size checks', async () => {
  const a = {...asset('sample.apk'),digest:null}
  const info = await apkInfo(app.repository,a,'universal',async () => new Response('abc'))
  assert.equal(info.sha256,'ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad')
  await assert.rejects(apkInfo(app.repository,a,'universal',async () => new Response('ab')), /Incomplete/)
})

test('invalid inputs and upstream errors fail generation', async () => {
  await assert.rejects(run([],{applicationId:'invalid'}), /pattern/)
  await assert.rejects(generate({...config,apps:[app,app]},()=>[]), /Duplicate/)
  await assert.rejects(generate(config,()=>{throw Error('HTTP 403')}), /403/)
})

test('pagination includes older stable releases', async t => {
  let pages = 0
  t.mock.method(globalThis, 'fetch', async url => {
    assert.ok(url.endsWith('page=' + ++pages))
    return Response.json(pages === 1 ? Array(100).fill({draft:true}) : [release(1)])
  })
  const result = await generate({...config,apps:[app]})
  assert.equal(result.apps[0].latestStableTag,'v1.0.1')
  assert.equal(pages,2)
})
