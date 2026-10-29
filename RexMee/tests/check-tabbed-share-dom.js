// A static fixture: validates generated host JS, origin, active-tabs and no implicit share navigation.
const vm=require('vm'),fs=require('fs'),assert=require('assert');
const dir=process.argv[2],js=n=>fs.readFileSync(`${dir}/tab-${n}.js`,'utf8');
const origin='https://filmy-hub.com', prefix=origin+'/api/share/go/';
let active=0,clicks=0,visible=true;
const label=['夸克网盘','115网盘'];
const tabs=label.map((t,i)=>({tagName:'BUTTON',disabled:false,textContent:t,
 matches(sel){return sel==='.detail-page__pan-tab--active'&&active===i},
 click(){active=i;clicks++}}));
const target='https://pan.quark.cn/s/153ee2a183ae';
const link={href:prefix+Buffer.from(target).toString('base64url'),
 querySelector(s){return {textContent:s.includes('name')?'西游记之大圣归来':'2026-10-13'}}};
const list={querySelectorAll(s){return s==='a.detail-page__share-link'&&active===0?[link]:[]}};
const empty={};
const dom={querySelectorAll(s){assert.equal(s,'button.detail-page__pan-tab');return tabs},
 querySelector(s){return s==='.detail-page__share-links'&&active===0?list:
 s==='.detail-page__no-links-text'&&active===1?empty:null}};
let ctx={document:dom,URL,location:{origin,pathname:'/detail/351694',search:'',hash:''}};
let out=JSON.parse(vm.runInNewContext(js('snapshot'),ctx,{timeout:1000}));
assert.equal(out.state,'FOUND');assert.equal(out.items.length,1);assert.equal(out.tabs.length,2);
assert.equal(clicks,0,'snapshot never clicks');
out=JSON.parse(vm.runInNewContext(js('click'),ctx,{timeout:1000}));
assert.equal(out.state,'CLICK_REQUESTED');assert.equal(clicks,1);
out=JSON.parse(vm.runInNewContext(js('snapshot'),ctx,{timeout:1000}));
assert.equal(out.active,1);assert.equal(out.state,'EMPTY');assert.equal(out.items.length,0);
ctx.location.origin='https://filmy-hub.com.evil.test';
out=JSON.parse(vm.runInNewContext(js('click'),ctx,{timeout:1000}));
assert.equal(out.state,'WRONG_PAGE');assert.equal(clicks,1);
ctx.location.origin=origin;ctx.location.pathname='/detail/other';
out=JSON.parse(vm.runInNewContext(js('snapshot'),ctx,{timeout:1000}));assert.equal(out.state,'WRONG_PAGE');
console.log('PASS: tab switch gated by origin/detail, read-only snapshot, empty and link panels');
