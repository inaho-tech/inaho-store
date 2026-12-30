import { readFileSync } from 'node:fs'
import { createHash } from 'node:crypto'
import Ajv from 'ajv/dist/2020.js'
import addFormats from 'ajv-formats'

const ajv = addFormats(new Ajv({ allErrors: true }))
const schema = name => ajv.compile(JSON.parse(readFileSync(
  new URL('../schemas/' + name + '.schema.json', import.meta.url), 'utf8')))
const validateInput = schema('apps')
const validateOutput = schema('catalog')

function check(validate, data) {
  if (!validate(data)) throw Error(ajv.errorsText(validate.errors))
}

async function listReleases(repo) {
  const headers = { Accept: 'application/vnd.github+json' }
  if (process.env.GITHUB_TOKEN) headers.Authorization = 'Bearer ' + process.env.GITHUB_TOKEN
  const releases = []
  for (let page = 1; ; page++) {
    const url = 'https://api.github.com/repos/' + repo + '/releases?per_page=100&page=' + page
    const response = await fetch(url, { headers, redirect: 'error', signal: AbortSignal.timeout(30000) })
    if (!response.ok) throw Error(repo + ': HTTP ' + response.status)
    const batch = await response.json()
    if (!Array.isArray(batch)) throw Error('Invalid releases: ' + repo)
    releases.push(...batch)
    if (batch.length < 100) return releases
  }
}

export async function apkInfo(repo, asset, abi, download = fetch) {
  const { name, browser_download_url: url, size: sizeBytes, digest } = asset
  const parsed = new URL(url)
  if (parsed.origin !== 'https://github.com' || !parsed.pathname.startsWith('/' + repo + '/releases/download/'))
    throw Error('Unexpected asset URL: ' + url)
  let sha256 = /^sha256:([0-9a-f]{64})$/i.exec(digest)?.[1].toLowerCase()
  if (!sha256) {
    // Public assets only. Never send the API token to the download host.
    const response = await download(url, { signal: AbortSignal.timeout(180000) })
    if (!response.ok) throw Error(name + ': HTTP ' + response.status)
    const hash = createHash('sha256')
    let bytes = 0
    for await (const chunk of response.body) {
      bytes += chunk.length
      if (bytes > sizeBytes) throw Error('Oversized APK: ' + name)
      hash.update(chunk)
    }
    if (bytes !== sizeBytes) throw Error('Incomplete APK: ' + name)
    sha256 = hash.digest('hex')
  }
  return { name, abi, url, sizeBytes, sha256, assetId: asset.id }
}

async function buildApp({ apkPatterns, abiPattern, ...app }, load) {
  const filters = apkPatterns.map(pattern => new RegExp(pattern, 'i'))
  const abiRegex = new RegExp(abiPattern, 'i')
  if (!abiPattern.includes('(?<abi>')) throw Error('Missing named abi group')
  const rows = (await load(app.repository))
    .filter(r => !r.draft && r.published_at && (!r.prerelease || app.allowPrerelease))
    .sort((a,b) => Date.parse(b.published_at) - Date.parse(a.published_at) || b.id - a.id)
  const releases = []
  const counts = [0, 0]
  for (const r of rows) {
    const channel = Number(r.prerelease)
    if (counts[channel] >= 5) continue
    const candidates = r.assets.filter(a => a.state === 'uploaded' && /\.apk$/i.test(a.name))
    const selected = new Map()
    for (const filter of filters) {
      for (const a of candidates) {
        if (!filter.test(a.name)) continue
        const match = abiRegex.exec(a.name)
        const abi = match ? match.groups.abi.toLowerCase() : 'universal'
        if (selected.has(abi)) throw Error('Ambiguous APK: ' + app.name + ' ' + r.tag_name + ' ' + abi)
        selected.set(abi, a)
      }
      if (selected.size) break
    }
    if (!selected.size) continue
    const apks = []
    for (const [abi, asset] of selected) apks.push(await apkInfo(app.repository, asset, abi))
    releases.push({
      tag: r.tag_name, versionName: r.tag_name.replace(/^v(?=\d)/i, ''),
      prerelease: r.prerelease, publishedAt: r.published_at,
      notesMarkdown: r.body ?? '', apks
    })
    counts[channel]++
  }
  return {
    ...app,
    latestStableTag: releases.find(r => !r.prerelease)?.tag ?? null,
    latestPrereleaseTag: releases.find(r => r.prerelease)?.tag ?? null,
    releases
  }
}

export async function generate(config, load = listReleases) {
  check(validateInput, config)
  const apps = []
  for (const app of config.apps) {
    if (apps.some(a => a.applicationId === app.applicationId ||
        a.repository.toLowerCase() === app.repository.toLowerCase()))
      throw Error('Duplicate app: ' + app.name)
    apps.push(await buildApp(app, load))
  }
  const result = { schemaVersion: 1, apps }
  check(validateOutput, result)
  return result
}
