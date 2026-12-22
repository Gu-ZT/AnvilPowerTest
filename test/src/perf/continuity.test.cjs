const assert = require('node:assert/strict');
const {test} = require('node:test');
const verify = require('./continuity.cjs');

// Only the coverage join is under test. These generated records do not measure throughput.
function fixture() {
    const stages = [{n:0}], rows = [{}], spans = [], frames = [], ticks = [];
    for (let stage = 1; stage <= 6; stage++) {
        const from = (stage - 1) * 1400, start = from * 50e6;
        stages.push({stage, layers:stage % 2 === 1 ? 1 : 2, n:2048, movers:512, pitch:8, display:'full', boxes:0,
            oit:'false', start_ns:start+5e9, end_ns:start+69e9});
        rows.push({valid:true, steady:true, first_links:true, hot_switch:true, no_setup_stall:true, no_warm_stall:true,
            no_sample_stall:true, frame_max:10, first_frame_ms:30, warm_max_ms:32, tick_max:10, warm_tick_ms:15,
            setup_tick_ms:12, view_mismatches:0});
        spans.push({stage, from_tick:from, to_tick:from+1400, start_ns:start, end_ns:start+70e9, frames:6750,
            frame_max_ms:32, tick_max_ms:15, post_max_ms:60, peak_tick:from+5, peak_post_tick:from+10,
            long_frames:0, long_ticks:0, long_posts:0});
        for (let i = 1; i <= 6400; i++) frames.push({stage, end_ns:start+5e9+i*10e6, frame_ns:10e6});
        for (let i = 60; i <= 1380; i++) ticks.push({stage, end_ns:start+i*50e6, server_tick:from+i, tick_ns:10e6});
    }
    return {stages, rows, spans, frames, ticks};
}

function check({stages,rows,spans,frames,ticks}) {
    verify(stages,rows,spans,frames,ticks);
}

test('accept complete coverage; reject short runs, stale clocks and missing frame samples', () => {
    const data = fixture();
    check(data);
    assert.throws(() => check({...data, spans:data.spans.slice(1)}), /six full/);
    data.spans[4].from_tick++;
    assert.throws(() => check(data), /discontinuous/);
    data.spans[4].from_tick--;
    data.frames.splice(999,1);
    assert.throws(() => check(data), /missing frames/);
});

test('a 100 ms gap, screenshot frame or failed first topology is not a clean run', () => {
    const data = fixture();
    const span = data.spans[1];
    span.post_max_ms = 100;
    assert.throws(() => check(data), /inconsistent post/);
    span.long_posts = 1;
    span.frame_max_ms = 175;
    span.long_frames = 1;
    data.rows[2].first_links = false;
    assert.throws(() => check(data), /1 frame >= 100 ms.*\n.*1 post >= 100 ms.*\n.*first_links/);
});

function withStarts() {
    const data = fixture();
    for (const span of data.spans) {
        Object.assign(span, {pre_max_ms:50, peak_pre_tick:span.from_tick + 1, long_pres:0});
    }
    for (const tick of data.ticks) tick.pre_ns = tick.end_ns - tick.tick_ns;
    return data;
}

test('reject partial Pre exports, out-of-order starts and understated peaks', () => {
    const data = withStarts();
    check(data);
    assert.throws(() => check({...data, spans:fixture().spans}), /partial Pre export/);
    assert.throws(() => check({...data, ticks:fixture().ticks}), /partial Pre export/);
    const t = data.ticks[3];
    t.pre_ns = t.end_ns + 1;
    assert.throws(() => check(data), /invalid Pre clock/);
    t.pre_ns = data.ticks[2].pre_ns;
    assert.throws(() => check(data), /discontinuous Pre/);
    t.pre_ns = t.end_ns;
    assert.throws(() => check(data), /Pre peak smaller/);
});

test('a long Pre gap alone fails, even outside the sampled ticks', () => {
    const data = withStarts();
    const span = data.spans[0];
    span.pre_max_ms = 100;
    assert.throws(() => check(data), /inconsistent pre/);
    span.long_pres = 1;
    assert.throws(() => check(data), /1 pre >= 100 ms/);
});
