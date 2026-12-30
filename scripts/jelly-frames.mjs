// Offline exporter for the pinned MIT-licensed Made of Jelly sources.
// Usage: node scripts/jelly-frames.mjs path/to/madeofjelly
// Android receives only vector drawing data, no React, scripts or network calls.
import fs from 'node:fs'
import path from 'node:path'
import vm from 'node:vm'
import assert from 'node:assert/strict'

const dir = path.join(process.argv[2] ?? '.local/jelly','source/icons')
const output = 'app/src/main/assets/jelly'
fs.mkdirSync(output,{recursive:true})
const files = fs.readdirSync(dir)
const fps = 60

// The icon runtime only needs a small subset of SVG DOM operations.
class Element {
  constructor(tag,attributes = {}) {
    this.localName = tag
    this.attrs = attributes
    this.children = []
    this.events = {}
  }
  get firstElementChild() { return this.children[0] }
  append(el) {
    if (el.parent) el.parent.children.splice(el.parent.children.indexOf(el),1)
    el.parent = this
    this.children.push(el)
  }
  getAttribute(k) { return this.attrs[k] ?? null }
  hasAttribute(k) { return k in this.attrs }
  setAttribute(k,v) { this.attrs[k] = String(v) }
  removeAttribute(k) { delete this.attrs[k] }
  getAttributeNames() { return Object.keys(this.attrs) }
  querySelectorAll(selector) {
    const all = this.children.flatMap(c => [c,...c.querySelectorAll('*')])
    if (selector === '*') return all
    if (selector === '[fill],[stroke]') return all.filter(c=>c.hasAttribute('fill')||c.hasAttribute('stroke'))
    return all.filter(c=>c.localName === selector)
  }
  querySelector(s) { return this.querySelectorAll(s)[0] }
  addEventListener(k,fn) { this.events[k] = fn }
  removeEventListener(k) { delete this.events[k] }
  contains(node) { return this === node || this.children.some(c=>c.contains(node)) }
}
function parse(svg) {
  const slot = new Element('span')
  let parent = slot
  for (const [tag,close,type] of svg.matchAll(/<(\/?)(\w+)[^>]*>/g)) {
    if (close) { parent = parent.parent; continue }
    const node = new Element(type,Object.fromEntries([...tag.matchAll(/([\w-]+)="([^"]*)"/g)].map(m=>[m[1],m[2]])))
    parent.append(node)
    if (!tag.endsWith('/>')) parent = node
  }
  assert.equal(parent,slot)
  return slot
}
function mul([a,b,c,d,x,y],[e,f,g,h,u,v]) {
  return [a*e+c*f,b*e+d*f,a*g+c*h,b*g+d*h,a*u+c*v+x,b*u+d*v+y]
}
const identity = [1,0,0,1,0,0]
function translate(x,y=0) { return [1,0,0,1,x,y] }
function transform(m,s='') {
  for (const [,name,args] of s.matchAll(/([A-Za-z]+)\(([^)]*)\)/g)) {
    const [x,y,z] = args.trim().split(/[\s,]+/).map(Number)
    if (name==='translate') m=mul(m,translate(x,y))
    else if(name==='scale') m=mul(m,[x,0,0,y??x,0,0])
    else if(name==='rotate') {
      const co=Math.cos(x*Math.PI/180),si=Math.sin(x*Math.PI/180)
      if (z!=null) m=mul(m,translate(y,z))
      m=mul(m,[co,si,-si,co,0,0])
      if (z!=null) m=mul(m,translate(-y,-z))
    } else throw Error(name)
  }
  assert(m.every(Number.isFinite))
  return m
}
function color(v,alpha) {
  if (v==='none') return 0
  const raw = v==='white'?'FFFFFF':v==='black'?'000000':v.slice(1)
  assert(/^[a-f\d]{6}([a-f\d]{2})?$/i.test(raw),v)
  return (Math.round(Math.min(1,Math.max(0,alpha))*parseInt(raw.slice(6)||'ff',16))<<24) | parseInt(raw.slice(0,6),16)
}
function exportIcon(file,name) {
  const source = fs.readFileSync(path.join(dir,file),'utf8')
  const slot = parse(JSON.parse(source.match(/const artwork = (.*);/)[1]))
  const svg = slot.firstElementChild
  const start = source.indexOf('function animate(')
  const end = source.indexOf('\n}',start)
  assert(start>0 && end>start)
  let now=0,frame
  const animate = vm.runInNewContext('('+source.slice(start,end+2)+')',{
    document:{createElementNS:(_,type)=>new Element(type)},
    matchMedia:()=>({matches:false}), performance:{now:()=>now},
    requestAnimationFrame(fn){frame=fn;return 1},cancelAnimationFrame(){frame=null}
  })
  const runtime = animate(slot,1,'click',slot)
  const paths = new Map(), frames=[]
  function capture() {
    const shapes=[]
    function visit(node,m,alpha,style) {
      const a=node.attrs
      m=transform(m,a.transform)
      alpha *= Number(a.opacity??1)
      if (alpha<.001) return
      const attrs={...style,...a}
      if (node.localName==='g') {
        node.children.forEach(c=>visit(c,m,alpha,attrs))
        return
      }
      let data
      if (node.localName==='path') {
        if (!paths.has(a.d)) paths.set(a.d,paths.size)
        data=[0,paths.get(a.d)]
      } else if(node.localName==='circle') data=[1,+a.cx||0,+a.cy||0,+a.r]
      else if(node.localName==='rect') data=[2,+a.x||0,+a.y||0,+a.width,+a.height,+a.rx||0]
      else throw Error(node.localName)
      const fill=color(attrs.fill??'black',alpha*(attrs['fill-opacity']??1))
      const stroke=color(attrs.stroke??'none',alpha*(attrs['stroke-opacity']??1))
      const width=Number(attrs['stroke-width']??1)
      const flags=(attrs['stroke-linecap']==='round'?1:0)|(attrs['stroke-linejoin']==='round'?2:0)
      assert([...data,width].every(Number.isFinite))
      shapes.push({m,fill,stroke,width,flags,data})
    }
    visit(svg.firstElementChild,identity,1,{})
    frames.push(shapes)
  }
  function play() {
    slot.events.pointerdown?.({pointerId:1,button:0,isPrimary:true})
    for(let i=0;i<fps*3;i++) {
      if(i===4) {
        slot.events.pointerup?.({pointerId:1})
        runtime.play()
      }
      now+=1000/fps
      const callback=frame
      frame=null
      callback?.(now)
      capture()
      if(i>=4 && !frame) return
    }
    throw Error('Non-settling icon '+file)
  }
  capture()
  play()
  // Toggle's click demo travels on -> off -> on. Pause at its left detent.
  const split=name==='toggle'?31:frames.length-1
  if(name==='toggle') assert(Math.abs(frames[split][1].m[4]+8)<.05)
  if(runtime.toggle) play()
  assert(frames.length>5)
  const out=Buffer.alloc(4*1024*1024)
  let p=0
  const i32=n=>{p=out.writeInt32BE(n,p)}
  const f32=n=>{p=out.writeFloatBE(n,p)}
  i32(fps); i32(split); i32(frames.length); i32(paths.size)
  for(const d of paths.keys()) {
    const bytes=Buffer.from(d)
    i32(bytes.length); bytes.copy(out,p); p+=bytes.length
  }
  for(const shapes of frames) {
    i32(shapes.length)
    for(const {m,fill,stroke,width,flags,data} of shapes) {
      m.forEach(f32);i32(fill);i32(stroke);f32(width);i32(flags);i32(data[0])
      data.slice(1).forEach(f32)
    }
  }
  fs.writeFileSync(path.join(output,name+'.bin'),out.subarray(0,p))
  console.log(name,split,frames.length,p)
}
for(const icon of fs.readdirSync('app/src/main/res/raw').filter(f=>f.endsWith('.svg'))) {
  const name=icon.slice(2,-4)
  const file=files.find(f=>f.toLowerCase()==='jelly'+name+'.jsx')
  try { exportIcon(file,name) } catch(e) {console.error(name,e.message,e.stack.split('\n')[1]);process.exitCode=1}
}
