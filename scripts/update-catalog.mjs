import { readFile, writeFile, rename } from 'node:fs/promises'
import { generate } from './catalog.mjs'

const input = JSON.parse(await readFile('apps.json', 'utf8'))
const catalog = await generate(input)
await writeFile('catalog.json.tmp', JSON.stringify(catalog, null, 2) + '\n')
await rename('catalog.json.tmp', 'catalog.json')
