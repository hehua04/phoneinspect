'use strict';
const assert = require('node:assert/strict');
const fs = require('node:fs');
const vm = require('node:vm');
const path = require('node:path');
const source = fs.readFileSync(path.join(__dirname, '../app/java/com/phoneinspect/StorageData.java'), 'utf8');
const field = source.split('static final String READ =')[1].split('static final class Item')[0];
const script = field.match(/"(?:[^"\\]|\\.)*"/g).map(s => JSON.parse(s)).join('');
const location = {href: 'https://test.example/page'};
const document = {cookie: 'a=value=1; dup=1; dup=2; empty='};
const values = new Map([['', ''], ["a'\\\n", '{"中文":true}'], ['big', 'a'.repeat(524287) + '😀tail']]);
let reads = 0;
function storage(map) {
    return {
        get length() {return map.size;},
        key(i) {return [...map.keys()][i] ?? null;},
        getItem(k) {reads++; return map.get(k) ?? null;}
    };
}
const window = {localStorage:storage(values),sessionStorage:storage(new Map([['one','session']]))};
const read = vm.runInNewContext(script, {window,document,location});
assert.equal(read(0,-1).items[0][1],'value=1');
assert.equal(read(0,-1).items.length,4);
assert.equal(read(0,-1).items[3][1],'');
assert.equal(read(1,-1).total,3);
assert.equal(read(2,-1).items[0][0],'one');
assert.equal(reads,0);
assert.equal(read(1,0).value,'');
assert.equal(read(1,1).value,'{"中文":true}');
assert.equal(read(1,2).value.length,524287);
assert.equal(read(2,0).value,'session');
assert.equal(read(2,1),null);
values.delete('');
assert.equal(read(1,0).key,"a'\\\n");
window.localStorage = storage(new Map(Array.from({length:1200},(_,i)=>[String(i),i])));
assert.equal(read(1,-1).items.length,1000);
assert.equal(read(1,-1).total,1200);
window.localStorage = storage(new Map([['k'.repeat(8193),'big'],['visible','next']]));
assert.equal(read(1,-1).items[0][1],1);
assert.equal(read(1,1).value,'next');
Object.defineProperty(window,'localStorage',{get(){throw Error('denied');}});
assert.equal(read(1,-1),null);
location.href='about:blank';
assert.equal(read(0,-1),null);
console.log('PASS: storage scope, duplicate cookies, empty values, lazy reads, Unicode, caps and access errors');
