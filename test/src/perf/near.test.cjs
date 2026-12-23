const assert = require('node:assert/strict');
const {test} = require('node:test');
const report = require('./near.cjs');

function fixture() {
    const stages = [{n:0, oit:'true'}], frames = [], ticks = [];
    for (let stage = 1; stage <= 10; stage++) {
        const display = ['full', 'links', 'shell', 'off', 'full'][(stage - 1) % 5];
        const start = stage * 2e9;
        stages.push({stage, display, n:256, pitch:2, layers:1, movers:0, throttle:'NONE', oit:'true', samples:10,
            start_ns:start, end_ns:start + 1e9});
        const visible = stage > 5 ? 187 : 256;
        for (let i = 1; i <= 10; i++) {
            frames.push({stage, width:1280, height:720, iconified:'false', tracked:256, view_mismatches:0, culling_mode:'frustum',
                edges:['full', 'links'].includes(display) ? 705 : 0, surfaces:['full', 'shell'].includes(display) ? visible : 0,
                oit_passes:3, visible:display === 'off' ? 0 : visible, frame_ns:1e8, extract_ns:2000, end_ns:start + i * 1e8});
        }
        for (let i = 1; i <= 20; i++) {
            ticks.push({stage, moves:0, tick_ns:2000000, server_tick:i, end_ns:start + i * 5e7});
        }
    }
    return [stages, frames, ticks];
}

test('near controls retain stalls and both full windows without converting a median into FPS', () => {
    const data = fixture();
    data[1][0].frame_ns += 45e6;
    data[1][0].end_ns += 45e6;
    data[1][1].frame_ns -= 45e6;
    const rows = report(...data);
    assert.equal(rows.length, 10);
    assert.equal(rows[0].frames_ge100, 9);
    assert.equal(rows[0].p99_ms, 145);
    assert.equal(rows[0].fps, 10);
    assert.equal(rows[9].surfaces, 187);
});

test('reject lost geometry, wrong viewpoint, missing passes, and gaps in sampling', () => {
    for (const change of [f => f.edges--, f => f.surfaces--, f => f.visible = 256, f => f.view_mismatches++,
        f => f.oit_passes--, f => f.end_ns++, f => f.iconified = 'true']) {
        const data = fixture();
        change(data[1][52]);
        assert.throws(() => report(...data), /Invalid/);
    }
    const data = fixture();
    data[2].splice(7, 1);
    assert.throws(() => report(...data), /Incomplete/);
});
