// Synthetic fixture exercises the generic ABI; NOT a claim of live Filmy-Hub DOM acceptance.
const fs=require('fs'),vm=require('vm'),assert=require('assert');
const dir=process.argv[2];
const src=(n)=>fs.readFileSync(`${dir}/catalog-${n}.js`,'utf8');
const href='https://filmy-hub.com/detail/285625';
const link={href,textContent:'小城良方',matches(s){return s==='a[href^="/detail/"]';},
 getAttribute(){return null;},querySelector(){return null;},querySelectorAll(){return [];}};
const list={querySelectorAll(s){assert.equal(s,'a[href^="/detail/"]');return [link];}};
const ctx={URL,location:{origin:'https://filmy-hub.com',pathname:'/search'},
 document:{querySelector(s){assert.equal(s,'main');return list;}}};
let out=JSON.parse(vm.runInNewContext(src('search'),ctx,{timeout:1000}));
assert.equal(out.state,'RESULTS');assert.equal(out.items.length,1);
assert.equal(out.items[0].id,'285625');assert.equal(out.items[0].title,'小城良方');
link.href='https://filmy-hub.com.evil.test/detail/285625';
out=JSON.parse(vm.runInNewContext(src('search'),ctx,{timeout:1000}));assert.equal(out.items.length,0);
link.href='https://filmy-hub.com/detail/285625?redirect=1';
out=JSON.parse(vm.runInNewContext(src('search'),ctx,{timeout:1000}));assert.equal(out.items.length,0);
link.href=href;
const overlay={innerText:'登录后即可使用搜索功能',getClientRects(){return [1];}};
ctx.window={getComputedStyle(){return {display:'block',visibility:'visible'};}};
ctx.document.querySelectorAll=()=>[];
link.href=href+'?type=tv';
out=JSON.parse(vm.runInNewContext(src('typed'),ctx,{timeout:1000}));
assert.equal(out.items[0].id,'285625~type=tv');
link.href=href+'?type=tv&redirect=1';
out=JSON.parse(vm.runInNewContext(src('typed'),ctx,{timeout:1000}));
assert.equal(out.items.length,0);
ctx.document.querySelectorAll=()=>[overlay];
out=JSON.parse(vm.runInNewContext(src('typed'),ctx,{timeout:1000}));
assert.equal(out.state,'LOGIN_REQUIRED');
ctx.document.querySelectorAll=()=>[];
list.innerText='暂无符合条件的影视';
out=JSON.parse(vm.runInNewContext(src('typed'),ctx,{timeout:1000}));
assert.equal(out.state,'EMPTY');
link.href=href;
const input={isConnected:true,disabled:false,tagName:'INPUT',type:'text',getClientRects(){return [1]},closest(){return null}};
let clicked=0;const button={isConnected:true,disabled:false,tagName:'BUTTON',textContent:'搜索',
 getClientRects(){return [1]},closest(){return null},click(){clicked++;}};
function Input(){};Object.defineProperty(Input.prototype,'value',{set(v){this._value=v;}});
const events=[];input.dispatchEvent=(e)=>events.push(e.type);
const Event=function Event(t){this.type=t};
const clear={...button,textContent:'',click(){throw Error('clicked clear control');}};
ctx.document={querySelector(){return input;},querySelectorAll(){return [clear,button];}};
ctx.HTMLInputElement=Input;Object.setPrototypeOf(input,Input.prototype);ctx.Event=Event;
// Ensure DOM mock includes visible element APIs after setting prototype.
out=JSON.parse(vm.runInNewContext(src('form'),ctx,{timeout:1000}));
assert.equal(out.state,'SEARCH_REQUESTED');assert.equal(input._value,'海贼王');
assert.deepEqual(events,['input','change']);assert.equal(clicked,1);
ctx.location.origin='https://filmy-hub.com.evil.test';
out=JSON.parse(vm.runInNewContext(src('form'),ctx,{timeout:1000}));
assert.equal(out.state,'WRONG_PAGE');assert.equal(clicked,1);
ctx.location.origin='https://filmy-hub.com';button.textContent='删除';
out=JSON.parse(vm.runInNewContext(src('form'),ctx,{timeout:1000}));
assert.equal(out.state,'FORM_NOT_FOUND');assert.equal(clicked,1);
ctx.location.pathname='/detail/285625';
const share='https://pan.quark.cn/s/abc123';
const body={innerText:'网盘链接：'+share,querySelectorAll(s){return s==='a[href]'?[{href:share,isConnected:true,closest(){return null;},getClientRects(){return [1];}}]:[];}};
ctx.document={querySelector(){return body;}};
ctx.window={getComputedStyle(){return {display:'block',visibility:'visible'};}};
out=JSON.parse(vm.runInNewContext(src('thread'),ctx,{timeout:1000}));
assert.equal(out.state,'LINK_AVAILABLE');assert.equal(out.links[0],share);
ctx.location.pathname='/detail/000285625';
out=JSON.parse(vm.runInNewContext(src('thread'),ctx,{timeout:1000}));
// Script accepts numeric IDs but host cross-check rejects noncanonical leading zeros.
assert.equal(out.state,'UNRECOGNIZED');
console.log('PASS: catalog synthetic DOM, search form explicit click, wrong origin, strict result URLs, Quark anchor');
