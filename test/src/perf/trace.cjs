// Usage: node test/src/perf/trace.cjs test/build/perf/run [chunks]
// Keep related measurements in the SAME Post-to-Post interval. Nested timers are not additive.
const fs = require('node:fs');
const path = require('node:path');
const root = path.resolve(process.argv[2]);
const chunks = process.argv[3] === 'chunks';
if (process.argv[3] && !chunks) throw Error('Expected chunks or no mode');

function read(name) {
    const lines = fs.readFileSync(path.join(root, `${name}.csv`), 'utf8').trim().split(/\r?\n/);
    const fields = lines.shift().split(',');
    return lines.map(line => {
        const values = line.split(',');
        if (values.length !== fields.length) throw Error(`Incomplete ${name} row`);
        return Object.fromEntries(fields.map((k, i) => [k, Number.isFinite(+values[i]) ? +values[i] : values[i]]));
    });
}

const rows = read('trace').filter(r => r.stage > 0);
if (!rows.length || rows.some((r,i) => !Number.isInteger(r.tick) || (i && rows[i-1].tick + 1 !== r.tick))) {
    throw Error('Missing or discontinuous server trace');
}
if (chunks) {
    const samples = read('chunks');
    if (samples.some(s => s.travel !== undefined && (s.travel !== samples[0].travel ||
        !['direct', 'prepared'].includes(s.travel) || !(s.post_ns > 0)))) throw Error('Invalid travel samples');
    if (samples.length !== 540 || rows.length !== samples.length) throw Error('Expected three 180-tick chunks phases');
    rows.forEach((r,i) => {
        const s = samples[i];
        if (s.phase !== Math.floor(i / 180) || s.elapsed !== i % 180 || s.tick_ms !== r.tick_ns / 1e6) {
            throw Error(`Chunk and trace clocks disagree at tick ${r.tick}`);
        }
        Object.assign(r, s);
    });
} else {
    // Reject left-over trace.csv from an earlier instrumented run, even if it used the same layout.
    const byTick = new Map(rows.map(r => [r.tick, r]));
    const ticks = read('ticks').filter(r => r.stage > 0);
    if (!ticks.length || ticks.some(t => {
        const row = byTick.get(t.server_tick);
        return !row || row.stage !== t.stage || row.tick_ns !== t.tick_ns;
    })) throw Error('Mismatched trace and tick samples');
}
const fields = Object.keys(rows[0]).filter(k => k.endsWith('_ns'));
const selected = new Map();
function select(row, reason) {
    if (!selected.has(row)) selected.set(row, []);
    selected.get(row).push(reason);
}
for (const row of rows) {
    if (row.op !== 'tick') select(row, row.op);
    if (row.save_calls) select(row, 'save');
}
const field = chunks ? 'phase' : 'stage';
for (const id of new Set(rows.map(r => r[field]))) {
    const group = rows.filter(r => r[field] === id);
    const keys = ['tick_ns', 'interval_ns'];
    if (chunks) keys.push('wire_ms', 'frame_ms', 'wait_ns');
    for (const key of keys) {
        const peak = group.reduce((a,b) => a[key] >= b[key] ? a : b);
        if (peak[key] > 0) select(peak, 'max_' + key.slice(0, -3));
    }
}
const extra = chunks ? ['control', 'phase', 'elapsed', 'wire_ms', 'wire_cpu_ms', 'calls', 'frame_ms', 'tracked', 'surfaces', 'edges'] : [];
if (chunks && rows[0].travel !== undefined) extra.push('travel');
const header = ['stage', 'tick', 'reason', 'view_calls', 'rebuild_calls', ...fields.map(k => k.slice(0,-3) + '_ms'), ...extra];
const data = rows.filter(r => selected.has(r)).map(r => [r.stage, r.tick, selected.get(r).join('+'), r.view_calls, r.rebuild_calls,
    ...fields.map(k => +(r[k] / 1e6).toFixed(4)), ...extra.map(k => r[k])]);
const file = path.join(root, '..', 'trace-report.csv');
fs.writeFileSync(file, [header, ...data].map(r => r.join(',')).join('\n') + '\n');
console.log(`${file}: ${data.length} selected from ${rows.length} intervals`);
