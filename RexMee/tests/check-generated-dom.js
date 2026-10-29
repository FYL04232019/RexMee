// Simulated page DOM only. Live-site verification still requires a device session.
const fs = require('fs');
const vm = require('vm');
const assert = require('assert');
const [searchFile, threadFile] = process.argv.slice(2);
const scripts = [fs.readFileSync(searchFile,'utf8'),fs.readFileSync(threadFile,'utf8')];
function el(text, extra={}) {return {textContent:text,innerText:text,isConnected:true,
 closest(){return null;},getClientRects(){return [1];},...extra};}
const a = el('影片 4K', {href:'https://www.hmxz.org/thread-26737.htm'});
const badge=el('夸克'); const author=el('昵称');
const row = {getAttribute(k){assert.equal(k,'data-tid');return '26737';},querySelector(s){
 if(s.startsWith('.subject a['))return a;if(s.includes('thread-author'))return author;return null;},
 querySelectorAll(s){return s.includes('badge')?[badge]:[];}};
const list={querySelectorAll(s){assert.equal(s,'li.thread[data-tid]');return [row];}};
let ctx = {URL,location:{origin:'https://www.hmxz.org',pathname:'/search.htm'},
 document:{querySelector(s){assert.equal(s,'ul.threadlist');return list;}},window:{getComputedStyle(){return {display:'block',visibility:'visible'};}}};
let output=JSON.parse(vm.runInNewContext(scripts[0],ctx,{timeout:1000}));
assert.equal(output.state,'RESULTS');assert.equal(output.items.length,1);
assert.equal(output.items[0].author,'昵称');assert.equal(output.items[0].id,'26737');
ctx.location.origin='https://www.hmxz.org.attacker.test';
assert.equal(JSON.parse(vm.runInNewContext(scripts[0],ctx,{timeout:1000})).state,'UNRECOGNIZED');
ctx.location={origin:'https://www.hmxz.org',pathname:'/thread-26737.htm'};
const url='https://pan.quark.cn/s/abc123?pwd=7890';
const cmd='复制整段内容，打开夸克APP。 奇咯咧 /~98a83alRlk~:/';
const item1=el('',{href:url});const item2=el(cmd);
const warning=el('回复后可见');
let share=true;
const body={innerText:url+' '+cmd,querySelectorAll(s){
 if(s==='.alert-warning')return share? [warning] : [warning];
 if(s==='a[href]')return share?[item1]:[];
 if(s.includes('blockquote'))return share?[item2]:[];
 return [];
}};
ctx.document={querySelector(s){assert.equal(s,'.message[isfirst="1"]');return body;}};
output=JSON.parse(vm.runInNewContext(scripts[1],ctx,{timeout:1000}));
assert.equal(output.state,'LINK_AVAILABLE');assert.deepEqual(output.links,[url]);
assert.deepEqual(output.shareTexts,[cmd]);
// Screenshot case: a post displays the URL and access code in separate visible lines.
body.innerText='链接：https://pan.quark.cn/s/9d6ac799cb69\n提取码：pKYd';
item1.href='https://pan.quark.cn/s/9d6ac799cb69';
output=JSON.parse(vm.runInNewContext(scripts[1],ctx,{timeout:1000}));
assert.equal(output.passcode,'pKYd');
assert.equal(output.links.length,1);
body.innerText='链接：https://pan.quark.cn/s/9d6ac799cb69\n提取码：pKYd\n访问码：zZZ7';
output=JSON.parse(vm.runInNewContext(scripts[1],ctx,{timeout:1000}));
assert.equal(output.passcode,''); // Ambiguous labels must not pair.
item1.href=url;

share=false; body.innerText='请回复后可见';
output=JSON.parse(vm.runInNewContext(scripts[1],ctx,{timeout:1000}));
assert.equal(output.state,'REPLY_REQUIRED');
ctx.location.pathname='/thread-evil.htm';
assert.equal(JSON.parse(vm.runInNewContext(scripts[1],ctx,{timeout:1000})).state,'UNRECOGNIZED');
console.log('PASS: generated v2 search/thread JS reads mock DOM; author, URL, App command, reply status and host lock');
