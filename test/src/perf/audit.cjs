// Same-run controls, NOT acceptance. Each layout runs every permutation of the three 3-second windows.
const fs = require('node:fs');
const path = require('node:path');
const root = path.resolve(process.argv[2]);
const schedule = 'FVN' + 'VNF' + 'NFV' + 'VFN' + 'FNV' + 'NVF';
const windowNs = 3e9;
function read(name) {
    const lines = fs.readFileSync(path.join(root, name + '.csv'), 'utf8').trim().split(/\r?\n/);
    const fields = lines.shift().split(',');
    return lines.map(line => {
        const values = line.split(',');
        if (values.length !== fields.length || values.includes('')) throw Error('Malformed ' + name + ' row');
        return Object.fromEntries(fields.map((key, i) => [key, Number.isFinite(+values[i]) ? +values[i] : values[i]]));
    });
}
const stages = read('stages'), frames = read('frames'), ticks = read('ticks');
const fmt = x => +x.toFixed(5);
const sum = (rows, key) => rows.reduce((n, x) => n + x[key], 0);
function summarize(samples) {
    const frames = samples.length;
    const duration = sum(samples, 'frame_ns');
    const avg = key => fmt(sum(samples, key) / (frames * 1e6));
    const times = samples.map(f => f.frame_ns).sort((a,b) => a - b);
    return {frames, seconds:fmt(duration / 1e9), fps:fmt(frames * 1e9 / duration), frame_ms:avg('frame_ns'),
        p99_ms:fmt(times[Math.ceil(.99 * frames) - 1] / 1e6), verify_ms:avg('verify_ns'), extract_ms:avg('extract_ns'),
        submit_ms:avg('submit_ns')};
}
if (stages.length !== 3 || stages[0].n !== 0 || frames.some(f => f.audit === undefined)) throw Error('Expected audit suite');
const rows = [], totals = [];
for (const layers of [1, 2]) {
    const s = stages[layers];
    const group = frames.filter(f => f.stage === layers);
    const motion = ticks.filter(t => t.stage === layers && t.end_ns > s.start_ns && t.end_ns <= s.end_ns);
    if (s.stage !== layers || s.layers !== layers || s.display !== 'full' || s.throttle !== 'NONE' || s.n !== 2048 ||
        s.movers !== 512 || s.pitch !== 8 || s.oit !== 'false' || s.boxes !== 0 || group.length !== s.samples ||
        s.end_ns - s.start_ns < schedule.length * windowNs || motion.length < 2 || !motion.every(t => t.moves === s.movers)) {
        throw Error('Unexpected layout, motion or duration for layer ' + layers);
    }
    let previous = s.start_ns;
    for (const f of group) {
        const index = Math.floor((previous - s.start_ns) / windowNs);
        const expected = f.audit === 'N' ? 0 : s.n;
        if (f.window !== index || f.audit !== schedule[index] || f.frame_ns <= 0 || f.end_ns !== previous + f.frame_ns ||
            f.tracked !== s.n || f.visible !== expected || f.links !== expected || f.surfaces !== s.n || f.edges <= 0 ||
            f.width !== 1280 || f.height !== 720 || f.iconified !== 'false' || f.oit_passes !== 0 || f.view_mismatches !== 0 ||
            ![f.verify_ns, f.extract_ns, f.submit_ns].every(n => Number.isFinite(n) && n >= 0)) {
            throw Error(`Invalid sample in layer ${layers} at ${f.end_ns}`);
        }
        previous = f.end_ns;
    }
    if (previous !== s.end_ns) throw Error('Frame clock mismatch');
    for (let window = 0; window < schedule.length; window++) {
        const part = group.filter(f => f.window === window);
        if (!part.length || !sum(part, 'submit_ns')) throw Error('Missing window or geometry timing');
        rows.push({layers, window, audit:schedule[window], ...summarize(part)});
    }
    for (const audit of 'FVN') totals.push({layers, audit, ...summarize(group.filter(f => f.audit === audit))});
}
const output = [Object.keys(rows[0]).join(','), ...rows.map(row => Object.values(row).join(','))];
fs.writeFileSync(path.join(root, '..', 'audit.csv'), output.join('\n') + '\n');
console.table(totals);
