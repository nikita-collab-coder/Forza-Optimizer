// Line icons of the installer (24×24, drawn with currentColor).
const ICONS = {
  home: '<path d="M3.2 10.6 12 3.4l8.8 7.2V20a1 1 0 0 1-1 1h-5.3v-6.2H9.5V21H4.2a1 1 0 0 1-1-1z" fill="currentColor" stroke="none"/>',
  sliders: '<path d="M3 7h10M17 7h4M3 17h4M11 17h10"/><circle cx="15" cy="7" r="2.4"/><circle cx="9" cy="17" r="2.4"/>',
  cube: '<path d="M12 2.8 20.2 7.4v9.2L12 21.2 3.8 16.6V7.4z"/><path d="M3.8 7.4 12 12l8.2-4.6M12 12v9.2"/>',
  brush: '<path d="M19.8 3.2a1.6 1.6 0 0 1 1 2.2l-5.6 9.4-3.2-2.4 6-8.6a1.6 1.6 0 0 1 1.8-.6z"/><path d="M11.4 13.4 14 15.4c-.4 3.2-3 5.4-7.6 5.4H3.2c1.6-1 2-2.4 2.4-4 .6-2.4 2.6-3.8 5.8-3.4z" fill="currentColor"/>',
  gear: '<circle cx="12" cy="12" r="3"/><path d="M12 2.6l1.6 2.3 2.7-.7.7 2.7 2.7.8-.7 2.7 2.3 1.6-2.3 1.6.7 2.7-2.7.8-.7 2.7-2.7-.7L12 21.4l-1.6-2.3-2.7.7-.7-2.7-2.7-.8.7-2.7L2.6 12l2.3-1.6-.7-2.7 2.7-.8.7-2.7 2.7.7z"/>',
  info: '<circle cx="12" cy="12" r="9.2"/><path d="M12 11v6"/><circle cx="12" cy="7.6" r=".6" fill="currentColor"/>',
  monitor: '<rect x="2.8" y="3.8" width="18.4" height="12.4" rx="1.6"/><path d="M12 16.2v3.6M7.6 20.2h8.8"/>',
  ticket: '<g fill="currentColor" stroke="none" shape-rendering="crispEdges"><rect x="2" y="14" width="2" height="2"/><rect x="2" y="16" width="2" height="2"/><rect x="4" y="12" width="2" height="2"/><rect x="4" y="18" width="2" height="2"/><rect x="6" y="10" width="2" height="2"/><rect x="6" y="20" width="2" height="2"/><rect x="8" y="8" width="2" height="2"/><rect x="8" y="20" width="2" height="2"/><rect x="10" y="6" width="2" height="2"/><rect x="10" y="18" width="2" height="2"/><rect x="12" y="4" width="2" height="2"/><rect x="12" y="16" width="2" height="2"/><rect x="14" y="2" width="2" height="2"/><rect x="14" y="14" width="2" height="2"/><rect x="16" y="2" width="2" height="2"/><rect x="16" y="6" width="2" height="2"/><rect x="16" y="12" width="2" height="2"/><rect x="18" y="4" width="2" height="2"/><rect x="18" y="10" width="2" height="2"/><rect x="20" y="6" width="2" height="2"/><rect x="20" y="8" width="2" height="2"/></g>',
  bolt: '<path d="M13.4 2.6 5 13.6h6.2l-1.6 7.8 8.4-11h-6.2z"/>',
  shield: '<path d="M12 2.8 19.6 5.6v5.6c0 4.8-3.2 8.6-7.6 10-4.4-1.4-7.6-5.2-7.6-10V5.6z"/>',
  layers: '<path d="M12 3.4 21 8l-9 4.6L3 8z"/><path d="M3 12l9 4.6 9-4.6M3 16l9 4.6 9-4.6"/>',
  rocket: '<path d="M14.4 3.6c2.6-1 5-1.2 6-.8.4 1 .2 3.4-.8 6l-6.4 6.4-4.6-4.6z"/><circle cx="16" cy="8" r="1.4"/><path d="M8.6 10.6 5 10.2 2.8 12.4l4.2 1.2M13.4 15.4l.4 3.6-2.2 2.2-1.2-4.2M6.8 17.2 4 20"/>',
  check: '<path d="M5 12.4 9.8 17 19 7.6" stroke-width="2.6"/>',
  arrow: '<path d="M4 12h15M13.6 6.4 19.2 12l-5.6 5.6" stroke-width="2.2"/>',
  folder: '<path d="M3 6.6a1.6 1.6 0 0 1 1.6-1.6h4.6l2 2.2h8.2A1.6 1.6 0 0 1 21 8.8V18a1.6 1.6 0 0 1-1.6 1.6H4.6A1.6 1.6 0 0 1 3 18z"/>',
  plus: '<path d="M12 5v14M5 12h14" stroke-width="2"/>',
  trash: '<path d="M4 6.6h16M9.4 6.6V4.4h5.2v2.2M6.2 6.6l.9 13a1.4 1.4 0 0 0 1.4 1.3h7a1.4 1.4 0 0 0 1.4-1.3l.9-13"/>',
  globe: '<circle cx="12" cy="12" r="9.2"/><path d="M2.8 12h18.4M12 2.8c2.6 2.6 3.8 5.6 3.8 9.2s-1.2 6.6-3.8 9.2c-2.6-2.6-3.8-5.6-3.8-9.2S9.4 5.4 12 2.8z"/>',
  download: '<path d="M12 3.6v11.2M7 10l5 5 5-5M4 19.6h16"/>',
  image: '<rect x="3" y="4" width="18" height="16" rx="2"/><circle cx="8.6" cy="9.4" r="1.8"/><path d="m3.4 18 5.4-5.4 4 4 2.6-2.6 5.2 5.2"/>',
  power: '<path d="M12 3v8"/><path d="M6.4 6.4a8 8 0 1 0 11.2 0"/>',
  min: '<path d="M5 12h14" stroke-width="1.8"/>',
  max: '<rect x="5" y="5" width="14" height="14" rx="1" stroke-width="1.8"/>',
  close: '<path d="M6 6l12 12M18 6 6 18" stroke-width="1.8"/>'
};

function icon(name, extraClass) {
  return '<svg class="icon ' + (extraClass || '') + '" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.7" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true">' + ICONS[name] + '</svg>';
}
