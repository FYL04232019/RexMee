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
const item1=el('',{href:url});const item2=el(cmd,{
 tagName:'BLOCKQUOTE',
 matches(s){return s.includes('blockquote');},
 querySelector(){return null;},querySelectorAll(){return [];}
});
const warning=el('回复后可见');
let share=true;
const body={innerText:url+' '+cmd,querySelectorAll(s){
 if(s==='.alert-warning')return share? [warning] : [warning];
 if(s==='a[href]')return share?[item1]:[];
 if(s==='p,h2,h3,h4,h5,blockquote,.alert')return share?[item2]:[];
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

// Unlocked real-post structure: each title owns its next share and access
// code. The App command belongs to its own, different resource.
const titleA='大话西游之月光宝盒[国粤多音轨+粤语配音+中文字幕].1995.1080p.BluRay.Remux.AVC.DTS-HD.MA.6.1.2Audio-SONYHD';
const titleB='大话西游之月光宝盒[国粤多音轨+简繁英字幕].1995.1080p.USA.BluRay.x265.10bit.DTS.2Audio-QuickIO';
const realUrl='https://pan.quark.cn/s/019913cb6aa4',realCmd='复制整段内容，打开「夸克网盘APP」即可获取。 亝另五词七并诶娃侬冉为忛 /~5ade3aWNPp~:/';
const anchor=el(realUrl,{href:realUrl});
function block(tagName,value,kind) {return el(value,{
 tagName,
 matches(s){return kind==='alert' ? s.includes('.alert-success') :
   tagName==='P' ? s.includes(', p') || s==='p' : s.includes('blockquote');},
 querySelector(){return null;},
 querySelectorAll(s){return kind==='link' && s==='a[href]' ? [anchor] : [];}
});}
const titleAEl=block('P',titleA,'title'),linkEl=block('BLOCKQUOTE','链接：'+realUrl,'link');
const codeEl=block('DIV','提取码：XFRx','alert');
const titleBEl=block('P',titleB,'title'),commandEl=block('DIV',realCmd,'alert');
const previousQuery=body.querySelectorAll;
body.innerText=[titleA,realUrl,'提取码：XFRx',titleB,realCmd].join('\n');
body.querySelectorAll=function(s) {
 if(s==='.alert-warning')return [];
 if(s==='a[href]')return [anchor];
 if(s==='p,h2,h3,h4,h5,blockquote,.alert')
   return [titleAEl,linkEl,codeEl,titleBEl,commandEl];
 if(s.includes('blockquote'))return [linkEl,commandEl];
 return [];
};
output=JSON.parse(vm.runInNewContext(scripts[1],ctx,{timeout:1000}));
assert.equal(output.state,'LINK_AVAILABLE');
assert.equal(output.entries.length,2);
assert.equal(output.entries[0].kind,'url');
assert.equal(output.entries[0].title,titleA);
assert.equal(output.entries[0].raw,realUrl);
assert.equal(output.entries[0].passcode,'XFRx');
assert.equal(output.entries[1].kind,'app');
assert.equal(output.entries[1].title,titleB);
assert.equal(output.entries[1].raw,realCmd);
assert.equal(output.entries[1].passcode,'');
body.querySelectorAll=previousQuery;

share=false; body.innerText='请回复后可见';
output=JSON.parse(vm.runInNewContext(scripts[1],ctx,{timeout:1000}));
assert.equal(output.state,'REPLY_REQUIRED');
ctx.location.pathname='/thread-evil.htm';
assert.equal(JSON.parse(vm.runInNewContext(scripts[1],ctx,{timeout:1000})).state,'UNRECOGNIZED');
console.log('PASS: generated v2 DOM with separate HMXZ title/share/code groups, reply status and host lock');
