// Usage: node tools/generate-coui-catalog.mjs <suqi8/coui checkout> <revision> <compose distribution> [marked module path]
// The distribution is the output of upstream :docs:demo:jsBrowserDistribution.
import { mkdir, readFile, readdir, writeFile, copyFile } from 'node:fs/promises'
import { createHash } from 'node:crypto'
import { join, resolve } from 'node:path'
import { fileURLToPath, pathToFileURL } from 'node:url'

const [source, revision, distribution, markedModule] = process.argv.slice(2)
if (!source || !distribution || !/^[a-f\d]{40}$/.test(revision ?? '')) {
    throw new Error('Provide the COUI source directory, its 40-character Git revision, and the compose distribution')
}
const { Marked } = await import(markedModule ? pathToFileURL(resolve(markedModule)).href : 'marked')
const docs = join(source, 'docs', 'components')
const destination = fileURLToPath(new URL('../app/src/main/assets/coui/', import.meta.url))
const demos = await readFile(join(source, 'docs/demo/src/commonMain/kotlin/Demo.kt'), 'utf8')
const demoIds = new Set([...demos.matchAll(/AvailableComponent\("[^"]+",\s*"([^"]+)"/g)].map(match => match[1]))
const files = (await readdir(docs)).filter(name => /^[a-z\d]+\.md$/.test(name) && name !== 'index.md')
const slugs = new Set(files.map(name => name.slice(0, -3)))
const entries = []

for (const name of files) {
    const slug = name.slice(0, -3)
    const sourceText = (await readFile(join(docs, name), 'utf8')).replace(/\r\n/g, '\n')
    const title = sourceText.match(/^# (.+)$/m)?.[1].trim()
    const matches = [...sourceText.matchAll(/<iframe\b[^>]+src="\.\.\/compose\/index\.html\?id=([A-Za-z\d]+)"[^>]*>/g)]
    if (!title || matches.length !== 1 || !demoIds.has(matches[0][1])) {
        throw new Error(`Missing title or upstream demo for ${name}`)
    }
    const demo = matches[0][1]
    const aliases = [...new Set([...sourceText.matchAll(/^import io\.github\.suqi8\.coui\.[\w.]+\.([\w]+)$/gm)]
        .map(match => match[1]))].join(' ')
    const article = sourceText
        .replace(/^# .+\n/, '')
        .replace(/<div[^>]*>\s*<iframe\b[^>]*>[\s\S]*?<\/iframe>\s*<\/div>/g, '')
        .replace(/^::: (?:tip|info|warning|danger|details)(?:\s+(.+))?$/gm, (_, label) => label ? `**${label}**\n` : '')
        .replace(/^:::\s*$/gm, '')
    const markdown = new Marked({
        gfm: true,
        walkTokens(token) {
            if (token.type !== 'link' && token.type !== 'image') return
            const local = token.href.match(/^(?:\.\/|\.\.\/components\/)([a-z\d]+)(?:\.md)?(#[\w-]+)?$/)
            if (local && slugs.has(local[1])) {
                token.href = `/reference/${local[1]}${local[2] ?? ''}`
            }
        },
        renderer: {
            html({ text }) {
                return /^<\/?(?:br|kbd|sub|sup)>$/i.test(text.trim()) ? text : ''
            },
            table(token) {
                return `<div class="table-scroll">${this.constructor.prototype.table.call(this, token)}</div>`
            }
        }
    })
    entries.push({ slug, title, demo, aliases, html: markdown.parse(article) })
}

entries.sort((left, right) => left.title.localeCompare(right.title, 'en'))
const demoJs = await readFile(join(distribution, 'demo.js'))
const compiledDemo = demoJs.toString('utf8')
for (const id of new Set(entries.map(entry => entry.demo))) {
    if (!compiledDemo.includes(JSON.stringify(id))) throw new Error(`Demo missing from the distribution: ${id}`)
}
const runtime = '6e23e5428398b92da386.wasm'
if (!compiledDemo.includes(runtime)) throw new Error('Update the bundled WebAssembly route to match the distribution')
const upstream = new Map([
    ['index.html', await readFile(join(distribution, 'index.html'))],
    ['demo.js', demoJs],
    [runtime, await readFile(join(distribution, runtime))]
])
await mkdir(join(destination, 'demo'), { recursive: true })
await writeFile(join(destination, 'catalog.json'), JSON.stringify({ revision, entries }))
await copyFile(join(source, 'LICENSE'), join(destination, 'LICENSE'))
for (const [name, data] of upstream) await writeFile(join(destination, 'demo', name), data)
const hashes = [...upstream].map(([name, data]) => `${createHash('sha256').update(data).digest('hex')}  ${name}`)
await writeFile(join(destination, 'NOTICE'),
    `COUI documentation and demos · Copyright compose-coui-ui contributors\nLicensed under Apache License 2.0. See LICENSE.\n\n` +
    `Reference source: https://github.com/suqi8/coui/tree/${revision}/docs\n` +
    'Demo distribution: https://suqi8.github.io/coui/compose/\n' +
    'CherryPick converts the documentation to offline HTML and bundles the demo distribution unchanged.\n\n' +
    `SHA-256 of the original demo files:\n${hashes.join('\n')}\n`)
console.log(`Bundled ${entries.length} COUI component reference pages and ${new Set(entries.map(entry => entry.demo)).size} distinct demos`)
