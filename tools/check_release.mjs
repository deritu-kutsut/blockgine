// Opens the finished jar of the mod and checks that it has everything it needs and nothing else.
// Run: gradlew :platform-fabric:jar and then node tools/check_release.mjs [jar]
import fs from 'node:fs';
import path from 'node:path';
import zlib from 'node:zlib';
import { fileURLToPath } from 'node:url';

const root = fileURLToPath(new URL('../', import.meta.url));
const text = file => fs.readFileSync(root + file, 'utf8');
const properties = Object.fromEntries(text('gradle.properties').split(/\r?\n/).filter(line => /^[\w.]+=/.test(line)).map(line => [line.slice(0, line.indexOf('=')), line.slice(line.indexOf('=') + 1).trim()]));
const version = properties.version;
const jar = process.argv[2] ?? `${root}platform-fabric/build/libs/blockgine-${version}.jar`;
const problems = [];
const check = (right, problem) => right || problems.push(problem);

/** Every file of a zip, from the list at its end. */
function unzip(file) {
  const zip = fs.readFileSync(file), files = new Map();
  const end = zip.lastIndexOf(Buffer.from('PK\x05\x06', 'latin1'));
  if (end < 0) throw new Error(`${file} is not a jar`);
  for (let i = 0, at = zip.readUInt32LE(end + 16); i < zip.readUInt16LE(end + 10); i++) {
    const packed = zip.readUInt32LE(at + 20), nameLength = zip.readUInt16LE(at + 28), start = zip.readUInt32LE(at + 42);
    const name = zip.toString('utf8', at + 46, at + 46 + nameLength);
    const from = start + 30 + zip.readUInt16LE(start + 26) + zip.readUInt16LE(start + 28), bytes = zip.subarray(from, from + packed);
    check(!files.has(name), `Twice in the jar: ${name}`);
    if (!name.endsWith('/')) files.set(name, zip.readUInt16LE(at + 10) ? zlib.inflateRawSync(bytes) : bytes);
    at += 46 + nameLength + zip.readUInt16LE(at + 30) + zip.readUInt16LE(at + 32);
  }
  return files;
}

const list = folder => fs.existsSync(root + folder) ? fs.readdirSync(root + folder, { recursive: true, withFileTypes: true }).filter(f => f.isFile())
  .map(f => path.relative(root + folder, path.join(f.parentPath, f.name)).replaceAll('\\', '/')) : [];

const files = unzip(jar);
const expected = new Set(['META-INF/MANIFEST.MF', 'META-INF/CREDITS.md', 'META-INF/LICENSE.md', 'META-INF/LICENSE-MIT.txt', 'fabric.mod.json', 'crystal-depths/index.txt']);
const sources = new Set();
for (const module of ['engine-core', 'demo-crystal-depths', 'platform-fabric']) {
  for (const file of list(`${module}/src/main/java`)) if (file.endsWith('.java')) sources.add(file.slice(0, -5));
  for (const file of list(`${module}/src/main/resources`)) {
    expected.add(file);
    if (file === 'fabric.mod.json' || !files.has(file)) continue;
    check(files.get(file).equals(fs.readFileSync(`${root}${module}/src/main/resources/${file}`)), `Different from the source: ${file}`);
  }
}
for (const name of sources) if (!name.endsWith('package-info')) expected.add(name + '.class');
for (const name of expected) check(files.has(name), `Missing: ${name}`);
for (const [name, bytes] of files) {
  check(expected.has(name) || name.endsWith('.class') && sources.has(name.slice(0, -6).replace(/\$.*/, '')), `Should not be there: ${name}`);
  if (name.endsWith('.class')) check(bytes.readUInt16BE(6) === 69, `Not compiled for Java 25: ${name}`);
  check(!/[A-Z]:[\\/]+Users[\\/]|\/home\/\w/.test(bytes.toString('latin1')), `Has a path of the computer that made it: ${name}`);
}

const mod = JSON.parse(files.get('fabric.mod.json') ?? '{}');
check(mod.id === 'blockgine', `The id is ${mod.id}`);
check(mod.version === version, `fabric.mod.json says version ${mod.version} and gradle.properties ${version}`);
check(mod.authors?.length && mod.license && mod.name && mod.description, 'fabric.mod.json lacks the name, the description, the authors or the licence');
check(mod.environment === 'client', 'The mod is only for the client');
check(mod.depends?.minecraft === '~' + properties.minecraft_version.split('.').slice(0, 2).join('.'), `It is built for Minecraft ${properties.minecraft_version} and asks for ${mod.depends?.minecraft}`);
check(mod.depends?.java === '>=25', `It asks for Java ${mod.depends?.java}`);
const number = v => v.replace(/^>=/, '').split('.').reduce((sum, part) => sum * 1000 + parseInt(part), 0);
check(mod.depends?.fabricloader?.startsWith('>=') && number(mod.depends.fabricloader) <= number(properties.loader_version), `It asks for Fabric Loader ${mod.depends?.fabricloader} and is built with ${properties.loader_version}`);
check(mod.depends?.['fabric-api'], 'It does not ask for Fabric API');
for (const main of Object.values(mod.entrypoints ?? {}).flat()) check(files.has(main.replaceAll('.', '/') + '.class'), `The entry point does not exist: ${main}`);
for (const config of mod.mixins ?? []) {
  const mixins = JSON.parse(files.get(config) ?? '{}');
  for (const name of [...mixins.mixins ?? [], ...mixins.client ?? []]) check(files.has(`${mixins.package}.${name}`.replaceAll('.', '/') + '.class'), `The mixin does not exist: ${name}`);
}

const names = (files.get('crystal-depths/index.txt') ?? '').toString().trim().split('\n');
for (const name of names) check(files.has('crystal-depths/' + name), `index.txt names a file that is not there: ${name}`);
for (const name of files.keys()) if (name.startsWith('crystal-depths/') && name !== 'crystal-depths/index.txt') check(names.includes(name.slice(15)), `index.txt does not name ${name}`);

const engine = /VERSION = "([^"]+)"/.exec(text('engine-core/src/main/java/dev/deritu/blockgine/core/Engine.java'))?.[1];
check(engine === version, `Engine.VERSION is ${engine} and gradle.properties says ${version}`);
const states = (file, pattern, value, what) => {
  const said = pattern.exec(text(file))?.[1];
  check(said === value, `${file}: ${what} says ${said ?? 'nothing'} and it is ${value}`);
};
const row = name => new RegExp(`^\\| ${name.replace(/[.*]/g, '\\$&')}[^|]*\\| ([^|]+?) \\|`, 'm');
const constant = (file, name) => new RegExp(`\\b${name} = "?([^",;]+)`).exec(text(file))?.[1];
const core = 'engine-core/src/main/java/dev/deritu/blockgine/', demo = 'demo-crystal-depths/src/main/java/dev/deritu/crystaldepths/';
states('README.md', /prototype, version (\d[\d.]*\d)/, version, 'its first lines');
for (const name of ['`version`', '`Engine.VERSION`', '`README.md`']) states('CHANGELOG.md', row(name), version, `the number of ${name}`);
states('CHANGELOG.md', row('`CrystalDepthsGame.VERSION`'), constant(demo + 'CrystalDepthsGame.java', 'VERSION'), 'the number of the game');
states('CHANGELOG.md', row('`Message.PROTOCOL`'), constant(core + 'net/Message.java', 'PROTOCOL'), 'the number of the network');
states('CHANGELOG.md', row('`Projects.FORMAT`'), constant(core + 'project/Projects.java', 'FORMAT'), 'the number of a shared game');
states('CHANGELOG.md', row('`SceneSerializer.FORMAT`'), constant(core + 'scene/SceneSerializer.java', 'FORMAT'), 'the number of a scene');
check(text('CHANGELOG.md').includes(`\n## ${version}`), `CHANGELOG.md has no part for ${version}`);
for (const file of ['README.md', 'docs/PLUGINS.md', 'docs/TRIAL.md']) {
  check(/(?:blockgine-|engine-core:)\d/.test(text(file)), `${file} does not name the jar`);
  for (const [found] of text(file).matchAll(/(?:blockgine-|engine-core:)\d[\d.]*\d/g)) check(found.endsWith(version) && /\D$/.test(found.slice(0, -version.length)), `${file} still says ${found}`);
}

if (problems.length) {
  console.error(problems.join('\n') + `\n${problems.length} problems in ${jar}`);
  process.exit(1);
}
console.log(`Right: ${jar}, version ${version}, ${files.size} files`);
