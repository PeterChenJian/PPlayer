// trim.js v1.9.18 | author: Peter | copyright (c) 2026 Peter
// created: 2026-12-23T14:26:32+08:00
// updated: 2026-12-23T14:26:32+08:00
// desc: 从当前录音提取波形并设置所属列表的片头和片尾秒数。

let trimDraft = null
let trimTimer
/** Recheck the media clock close to the tail, including at changed playback rates.
 * @returns {void} No scheduled work for untrimmed tracks. @throws None. */
function scheduleOutro() {
  clearTimeout(trimTimer)
  if (apple || !ready || trimDraft || !wanted || audio.paused || audio.seeking) return
  const end = trimBounds(duration)[1]
  if (end >= duration) return
  const remaining = end - audio.currentTime
  if (remaining <= 0) return step(1,true)
  if (remaining <= 2) trimTimer = setTimeout(scheduleOutro,Math.max(10,remaining*1000/audio.playbackRate))
}
let trimPeaks = null
let decodingTrim = false

/** Read a bounded preview only on demand. Large files retain the seek ruler.
 * @param {number} gen Source generation. @returns {Promise<void>} Painted when available. @throws None. */
async function readTrimPeaks(gen) {
  if (decodingTrim || (!apple && duration > 1200)) return
  decodingTrim = true
  try {
    const data = await host.call('waveform',{id:db.id,demo:current()?.demo,gen})
    if (!data || gen !== generation || !trimDraft) return
    let peaks = data
    if (!apple) {
      const offline = new OfflineAudioContext(1,1,8000)
      const buffer = await offline.decodeAudioData(data.buffer)
      const pcm = buffer.getChannelData(0)
      peaks = Array.from({length:91}, (_,i) => {
        let peak = 0
        for (let j=Math.floor(i*pcm.length/91); j<(i+1)*pcm.length/91; j+=4)
          peak = Math.max(peak,Math.abs(pcm[j]))
        return peak
      })
    }
    if (!trimDraft || gen !== generation || peaks.length !== 91) return
    const largest = Math.max(...peaks,0.001)
    trimPeaks = peaks.map(p=>Math.sqrt(p/largest))
    drawTrim()
  } catch {
    // A playable file can have no independent decoder for preview.
  } finally { decodingTrim = false }
}
/** Get this queue's offsets in seconds. @returns {number[]} Intro and outro. @throws None. */
function trimValues() {
  const list = db.lists.find(l => l.id === db.list)
  return [list?.introSec || 0, list?.outroSec || 0]
}
/** Resolve playable boundaries, leaving short tracks and previews intact.
 * @param {number} length Full track seconds. @returns {number[]} Start and exclusive end. @throws None. */
function trimBounds(length) {
  const [a,b] = trimValues()
  return !trimDraft && a + b < length ? [a, length - b] : [0, length]
}
/** Normalize a resume point to playable content. @param {number} at Seconds. @returns {number} Valid cursor. @throws None. */
function trimResume(at) {
  const [start,end] = trimBounds(duration)
  return at < start || (end < duration && at >= end) ? start : at
}
/** Reflect active settings in the player without changing the open draft. @returns {void} @throws None. */
function trimStatus() {
  const entry = $('trim')
  entry.hidden = !(ready && duration > 0 && Number.isFinite(duration))
  const [a,b] = trimValues()
  const label = a || b ? t('trim_badge',clock(a),clock(b)) : t('trim')
  if (entry.textContent !== label) entry.textContent = label
  if (!trimDraft) return
  const state = wanted ? 'pause' : 'play'
  if ($('trimPlay').dataset.state !== state) {
    $('trimPlay').dataset.state = state
    $('trimPlay').innerHTML = icon(state)
    $('trimPlay').setAttribute('aria-label', t(state))
  }
  $('trimNow').textContent = clock(position)
  $('trimSeek').value = position
  drawTrim()
}
/** Draw time divisions, excluded regions and the playhead at device resolution. @returns {void} @throws None. */
function drawTrim() {
  const canvas = $('trimTicks'), g = canvas.getContext('2d')
  const w = canvas.clientWidth, h = canvas.clientHeight, scale = devicePixelRatio
  if (!trimDraft || !w || !duration) return
  canvas.width = w * scale
  canvas.height = h * scale
  g.scale(scale,scale)
  const tint = getComputedStyle(canvas).color
  const [a,b] = trimDraft
  for (let i=0; i<=90; i++) {
    const at = i / 90 * duration
    g.fillStyle = at < a || at > duration-b ? '#ffffff35' : tint
    const size = h * (trimPeaks ? .07 + .8*trimPeaks[i] : i%10 === 0 ? .84 : i%5 === 0 ? .63 : .4)
    g.fillRect(i/90*(w-2), (h-size)/2, 2, size)
  }
  g.fillStyle = 'white'
  const x = position / duration * (w-2)
  g.fillRect(x,0,2,h)
  g.beginPath()
  g.arc(x+1,4,4,0,Math.PI*2)
  g.fill()
}
/** Update both offsets and keep invalid ranges out of storage. @returns {void} @throws None. */
function showTrimDraft() {
  const [a,b] = trimDraft
  const invalid = a + b >= duration
  $('trimApply').disabled = invalid
  $('trimInterval').textContent = invalid ? '—' : clock(a)+' – '+clock(duration-b)
  $('trimSummary').textContent = invalid ? t('trim_invalid') : t('trim_scope',clock(a),clock(b),listName(currentList()))
  $('trimParts').querySelectorAll('b').forEach((label,i)=>{label.textContent = clock(trimDraft[i])})
  trimStatus()
}
/** Close a preview and restore the active boundaries. @param {boolean} changing Source is being replaced.
 * @returns {void} @throws DOMException if local storage is full. */
function closeTrim(changing = false) {
  if (!trimDraft) return
  trimDraft = null
  trimPeaks = null
  $('trimSheet').close()
  document.body.classList.remove('trimming')
  if (changing || !ready) return
  const at = trimResume(position)
  if (at !== position) seek(at)
  if (apple) host.call('trim', { gen:generation, outro:duration-trimBounds(duration)[1] })
  progress(true)
  scheduleOutro()
}
/** Preview the whole recording, then apply seconds only to its owning playlist.
 * @returns {void} @throws DOMException if the modal cannot open. */
function openTrim() {
  if (!ready || !duration || trimDraft) return
  const list = db.lists.find(l => l.id === db.list)
  trimDraft = trimValues()
  if (apple) host.call('trim', { gen:generation, outro:0 })
  $('trimTrack').textContent = listName(list) + ' · ' + titleOf(current())
  $('trimApply').textContent = t('trim_apply',list.tracks.length)
  $('trimSeek').max = duration
  $('trimSeek').setAttribute('aria-label',t('trim_seek'))
  $('trimTotal').textContent = clock(duration)
  $('trimLength').textContent = '/ ' + clock(duration)
  $('trimParts').replaceChildren()
  for (const i of [0,1]) {
    const part = el('div','trim-part'), line = el('div','trim-line')
    const name = t(i ? 'trim_outro' : 'trim_intro')
    const label = el('strong','',name)
    line.append(button('−',()=>{trimDraft[i]=Math.max(0,trimDraft[i]-1); showTrimDraft()}), el('b'),
      button('+',()=>{trimDraft[i]++; showTrimDraft()}))
    line.firstChild.setAttribute('aria-label',name+' '+t('trim_less'))
    line.lastChild.setAttribute('aria-label',name+' '+t('trim_more'))
    part.append(label,line,button(t(i?'trim_end':'trim_start'),()=>{
      trimDraft[i]=Math.round(i ? duration-position : position)
      showTrimDraft()
    }))
    $('trimParts').append(part)
  }
  $('trimReset').onclick = () => {trimDraft=[0,0]; showTrimDraft()}
  $('trimApply').onclick = () => {
    if (!trimDraft || trimDraft[0]+trimDraft[1]>=duration || list.id !== db.list) return
    list.introSec = trimDraft[0]
    list.outroSec = trimDraft[1]
    closeTrim()
  }
  $('trimCancel').onclick = () => closeTrim()
  $('trimSheet').oncancel = () => closeTrim()
  $('trimSeek').oninput = e => seek(Number(e.target.value))
  $('trimBack').onclick = () => command('rewind')
  $('trimForward').onclick = () => command('forward')
  $('trimPlay').onclick = () => command('toggle')
  document.body.classList.add('trimming')
  $('trimSheet').showModal()
  readTrimPeaks(generation)
  showTrimDraft()
}
