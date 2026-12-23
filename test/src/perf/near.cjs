const fs = require('node:fs');
const path = require('node:path');
const read = require('./read.cjs');
const modes = ['full', 'links', 'shell', 'off', 'full'];
const round = n => +n.toFixed(4);

function percentiles(rows, key) {
    const times = rows.map(r => r[key]).sort((a, b) => a - b);
    return q => round(times[Math.ceil(q * times.length) - 1] / 1e6);
}

function report(stages, frames, ticks) {
    if (stages.length !== 1 + modes.length * 2 || stages[0].n !== 0) throw Error('Expected complete near suite');
    const rows = [];
    for (let id = 1; id < stages.length; id++) {
        const s = stages[id], mode = modes[(id - 1) % modes.length];
        const near = id > modes.length;
        const visible = near ? 187 : 256;
        // Horizontal and vertical edges of the 16x16 sheet plus one diagonal per square.
        const edges = ['links', 'full'].includes(mode) ? 2 * 16 * 15 + 15 * 15 : 0;
        const surfaces = ['shell', 'full'].includes(mode) ? visible : 0;
        const sample = frames.filter(f => f.stage === id);
        if (s.stage !== id || s.n !== 256 || s.pitch !== 2 || s.movers !== 0 || s.layers !== 1 || s.display !== mode ||
            s.throttle !== 'NONE' || !['false', 'true'].includes(s.oit) || s.oit !== stages[0].oit ||
            sample.length !== s.samples || s.end_ns - s.start_ns < 1e9) throw Error(`Unexpected stage ${id}`);
        let end = s.start_ns;
        for (const f of sample) {
            if (f.width !== 1280 || f.height !== 720 || f.iconified !== 'false' || f.tracked !== s.n || f.view_mismatches !== 0 ||
                f.culling_mode !== 'frustum' || f.edges !== edges || f.surfaces !== surfaces || f.oit_passes !== (s.oit === 'true' ? 3 : 0) ||
                f.visible !== (mode === 'off' ? 0 : visible) || !(f.frame_ns > 0 && f.extract_ns >= 0) || f.end_ns - end !== f.frame_ns) {
                throw Error(`Invalid near-suite frame in stage ${id} at ${f.end_ns}`);
            }
            end = f.end_ns;
        }
        const server = ticks.filter(t => t.stage === id && t.end_ns > s.start_ns && t.end_ns <= s.end_ns);
        if (end !== s.end_ns || !server.length || server.some((t, i) => t.moves || !(t.tick_ns > 0) ||
            (i > 0 && t.server_tick !== server[i - 1].server_tick + 1))) throw Error(`Incomplete clocks in stage ${id}`);
        const p = percentiles(sample, 'frame_ns');
        rows.push({stage:id, view:near ? 'near' : 'far', mode, oit:s.oit, frames:sample.length, edges, surfaces,
            fps:round(sample.length * 1e9 / (end - s.start_ns)), p50_ms:p(.5), p95_ms:p(.95), p99_ms:p(.99), max_ms:p(1),
            frames_ge100:sample.filter(f => f.frame_ns >= 1e8).length, extract_p50_ms:percentiles(sample, 'extract_ns')(.5),
            tick_p50_ms:percentiles(server, 'tick_ns')(.5), tick_p99_ms:percentiles(server, 'tick_ns')(.99)});
    }
    return rows;
}

module.exports = report;
if (require.main === module) {
    const root = path.resolve(process.argv[2]);
    const rows = report(read(root, 'stages'), read(root, 'frames'), read(root, 'ticks'));
    const lines = [Object.keys(rows[0]).join(','), ...rows.map(r => Object.values(r).join(','))];
    fs.writeFileSync(path.join(root, '..', 'near.csv'), lines.join('\n') + '\n');
    console.table(rows);
}
