// ports/desktop/mini.js v1.9.24 | author: Peter | copyright (c) 2026 Peter
// created: 2026-12-15T19:20:51+08:00
// updated: 2026-12-23T15:37:45+08:00
// desc: 绘制九列实时迷你频谱，用独立的最后一列显示高音并保留点击打开。

const keys = ['previous', 'rewind', 'toggle', 'forward', 'next']
for (const command of keys) {
  const btn = document.createElement('button')
  btn.id = command
  btn.onclick = () => playerHost.call('control', { command })
  document.querySelector('nav').append(btn)
}
document.querySelector('#close').onclick = () => playerHost.call('close')
document.querySelector('#title').onclick = document.querySelector('#meter').onclick = () =>
  playerHost.call('open')
const meter = document.querySelector('canvas').getContext('2d')
/** Compress 17 measured bands into eight columns and preserve HIGH separately.
 * @param {number[]} bands Interleaved main and peak heights in 63 rows.
 * @returns {void} Draws the latest frame. @throws None. */
function drawMeter(bands) {
  meter.fillStyle = '#061d24'
  meter.fillRect(0, 0, 90, 90)
  const edges = [0,2,4,6,8,10,12,14,17,18]
  for (let i = 0; i < 9; i++) {
    let level = 0, peak = 0
    for (let k = edges[i]; k < edges[i+1]; k++) {
      level = Math.max(level, bands[k*2])
      peak = Math.max(peak, bands[k*2+1])
    }
    const x = 10 + i*8
    for (let j = 0; j < 20; j++) {
      meter.fillStyle = j >= Math.max(1, Math.round(level*19/63)) ? '#10303a'
        : i === 8 ? '#ffdc32' : 'rgb(' + Math.min(255,j*14) + ',232,250)'
      meter.fillRect(x,73-j*3,6,2)
    }
    if (peak > 0) {
      meter.fillStyle = i === 8 ? '#fff092' : '#f3feff'
      meter.fillRect(x,73-Math.ceil(peak*19/63)*3,6,2)
    }
  }
}
drawMeter(Array(36).fill(0))
playerHost.listen(({ state, bands }) => {
  if (bands) return drawMeter(bands)
  if (!state) return
  document.querySelector('#title').textContent = state.title
  keys.forEach((key, i) => {
    const btn = document.getElementById(key)
    const symbol = key === 'toggle' ? (state.loading ? 'loading' : state.playing ? 'pause' : 'play') : key
    if (btn.dataset.state !== symbol) {
      btn.dataset.state = symbol
      btn.innerHTML = icon(symbol)
    }
    btn.setAttribute('aria-label', state.labels[i])
    btn.title = state.labels[i]
  })
})
