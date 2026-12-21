'use strict';
// Exercise the performance snippets injected by MainActivity: observers, milestones and resources.
const assert = require('node:assert/strict');
const fs = require('node:fs');
const vm = require('node:vm');
const path = require('node:path');
const source = fs.readFileSync(path.join(__dirname, '../app/java/com/phoneinspect/MainActivity.java'), 'utf8');
function javaString(name) {
    const m = source.match(new RegExp('private static final String ' + name + ' =([\\s\\S]*?)";'));
    assert.ok(m, name + ' declaration not found');
    return (m[1] + '"').match(/"(?:[^"\\]|\\.)*"/g).map(s => JSON.parse(s)).join('');
}
const observers = [];
class FakeObserver {
    constructor(cb) { this.cb = cb; observers.push(this); }
    observe(opts) { this.type = opts.type; this.opts = opts; }
}
const resources = [
    {name: 'https://example.test/app.js', initiatorType: 'script', startTime: 120.5, duration: 300.2, transferSize: 900, encodedBodySize: 800, decodedBodySize: 2000},
    {name: 'https://example.test/a.css', initiatorType: 'link', startTime: 60, duration: 40, transferSize: 20, encodedBodySize: 18, decodedBodySize: 50},
    {name: 'data:text/plain,x', initiatorType: 'other', startTime: 1, duration: 1},
];
const performance = {
    timeOrigin: 1700000000000,
    now: () => 5,
    timing: {navigationStart: 1699999999000, responseStart: 1700000000000, domInteractive: 1700000000250, domContentLoadedEventEnd: 1700000000400, loadEventEnd: 1700000000900, responseEnd: 1700000000180},
    nav: [{responseStart: 100, domInteractive: 250, domContentLoadedEventEnd: 400, loadEventEnd: 900, responseEnd: 180, duration: 950}],
    paint: [{name: 'first-contentful-paint', startTime: 320.5}],
    getEntriesByType(type) {
        if (type === 'navigation') return this.nav;
        if (type === 'resource') return resources;
        if (type === 'paint') return this.paint;
        return [];
    }
};
const window = new EventTarget();
window.performance = performance;
const console_ = {log() {}, info() {}, warn() {}, error() {}, debug() {}};
for (const k of Object.keys(console_)) window[k] = console_[k];
const document = new EventTarget();
document.head = {appendChild() {}};
document.documentElement = {style: {}, appendChild() {}};
document.createElement = () => ({style: {}});
const ctx = {window, document, performance, PerformanceObserver: FakeObserver, console: console_,
    getComputedStyle: () => ({}), PI: {log() {}, element() {}, domChunk() {}, domDone() {}}};
vm.runInNewContext(javaString('JS'), ctx);
assert.equal(observers.length, 2, 'paint observers installed once');
assert.equal(observers[0].opts.buffered, true);
observers.find(o => o.type === 'largest-contentful-paint').cb({getEntries: () => [{startTime: 640}]});
const shift = observers.find(o => o.type === 'layout-shift');
shift.cb({getEntries: () => [{hadRecentInput: false, value: 0.03}, {hadRecentInput: true, value: 0.2}, {hadRecentInput: false, value: 0.02}]});
vm.runInNewContext(javaString('PERF_JS'), {window, Date});
const out = JSON.parse(window.__PI_PERF());
assert.equal(out.origin, 1700000000000);
assert.equal(out.ttfb, 100);
assert.equal(out.di, 250);
assert.equal(out.dcl, 400);
assert.equal(out.load, 900);
assert.equal(out.re, 180);
assert.equal(out.fcp, 320.5);
assert.equal(out.lcp, 640);
assert.ok(Math.abs(out.cls - 0.05) < 1e-9, 'only entries without recent input count, ' + out.cls);
assert.equal(out.total, 3);
assert.equal(out.res.length, 2, 'non-http resource entries are dropped');
assert.deepEqual([out.res[0][1], out.res[0][2], out.res[0][4]], ['script', 120.5, 900]);

// Legacy fallback: no Navigation Timing Level 2 entry, only performance.timing.
performance.nav = [];
const legacy = JSON.parse(window.__PI_PERF());
assert.equal(legacy.origin, 1699999999000);
assert.equal(legacy.ttfb, 1000);
assert.equal(legacy.di, 1250);
assert.equal(legacy.dcl, 1400);
assert.equal(legacy.load, 1900);
assert.equal(legacy.re, 1180);

// A page still loading has zeroed milestones; collection must not throw.
performance.nav = [{responseStart: 0, domInteractive: 0, domContentLoadedEventEnd: 0, loadEventEnd: 0, responseEnd: 0, duration: 0}];
const early = JSON.parse(window.__PI_PERF());
assert.equal(early.ttfb, 0);
assert.equal(early.load, 0);
console.log('PASS: perf collects milestones, resources and observers');
