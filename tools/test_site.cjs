const fs = require('node:fs');
const vm = require('node:vm');
const assert = require('node:assert/strict');
// Exercise the DOM bindings without a browser, email application or external service.
const src = fs.readFileSync('docs/site-config.js','utf8').replace(/effectiveDate: "[^"]*"/, 'effectiveDate: ""');
const urls = ['','privasi/','hapus-akun/','syarat/','unduh/'];
for (const mode of ['draft','ready','badMail']) {
 let mailto=0, fields=0, notices=0;
 const detailNames=new Set();
 for (const url of urls) {
  const html = fs.readFileSync('docs/'+url+'index.html','utf8');
  const els = Array.from(html.matchAll(/<[^>]*\sdata-(detail|email-subject|draft|missing-email)(?:="([^"]+)")?[^>]*>/g),([tag,name,value])=>({name,hidden:tag.includes(' hidden'),dataset:{detail:value,emailSubject:value}}));
  const document = {querySelectorAll:q=>els.filter(e=>'[data-'+e.name+']'===q)};
  const testSrc = mode==='ready'?src.replace('effectiveDate: ""','effectiveDate: "14 Desember 2026"'):mode==='badMail'?src.replace('admin@yasin-anr.my.id','invalid'):src;
  vm.runInNewContext(testSrc,{document},{timeout:1500});
  for (const el of els) {
   if(el.name==='detail'){
    fields++;
    detailNames.add(el.dataset.detail);
    if(mode==='ready')assert.ok(el.textContent?.length>0);
    if(el.dataset.detail==='supportRetention')assert.ok(el.textContent.startsWith('90 hari'));
    if(el.dataset.detail==='firestoreLocation')assert.equal(el.textContent,'asia-southeast2');
   }
   if(el.name==='email-subject'){
     mailto++; assert.equal(el.hidden,mode==='badMail');
     if(mode!=='badMail'){
      const u=new URL(el.href);
      assert.equal(u.protocol,'mailto:');assert.equal(u.pathname,'admin@yasin-anr.my.id');
      assert.equal(u.searchParams.get('subject'),url==='privasi/'?'Privasi Catbit':'Permintaan hapus akun Catbit');
      assert.deepEqual([...u.searchParams.keys()],['subject']);
     }else assert.equal(el.href,undefined);
   }
   if(el.name==='draft'){notices++;assert.equal(el.hidden,mode==='ready')}
   if(el.name==='missing-email')assert.equal(el.hidden,mode!=='badMail');
  }
  assert.ok(html.includes('lang="id"'));
  assert.equal((html.match(/<h1[> ]/g)||[]).length,1);
 }
 assert.equal(mailto,2);assert.equal(notices,2);
 assert.deepEqual([...detailNames].sort(),['diagnostics','firestoreLocation','privacyEmail','supportRetention']);
 console.log(mode,urls.length,'pages',mailto,'mail links',fields,'details',notices,'notices OK')
}
