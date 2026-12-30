(() => {
  if (window !== window.top || !['minebounds.com','www.minebounds.com'].includes(location.hostname)) return;
  const hide = node => node && node.setAttribute('data-eu-hidden','');
  const path = a => { try {return new URL(a.href,location.href).pathname.replace(/\/$/,'');} catch {return '';} };
  const top = e => {const r=e.getBoundingClientRect();return r.height>0 && r.top<190 && r.bottom>=0;};
  let canGoBack = false;
  let position = null;
  let currentLayer = null;
  let marker = null;
  let firstView = true;
  function centrePlayer() {
    const stage = currentLayer?.closest('.wm-stage');
    if (!stage || !marker?.isConnected) return;
    const view = stage.getBoundingClientRect(), dot = marker.getBoundingClientRect();
    // Use the map's own arrow-key panning (120 CSS pixels per step) to preserve its camera state.
    for (const [distance, negative, positive] of [
      [dot.left+dot.width/2-view.left-view.width/2, 'ArrowLeft','ArrowRight'],
      [dot.top+dot.height/2-view.top-view.height/2, 'ArrowUp','ArrowDown']]) {
      const steps = Math.min(256, Math.round(Math.abs(distance)/120));
      for (let i=0;i<steps;i++) stage.dispatchEvent(new KeyboardEvent('keydown',{
        key:distance<0?negative:positive, bubbles:true, cancelable:true
      }));
    }
  }
  function showPosition() {
    const layer = /^\/worldmap\/?$/.test(location.pathname) && document.querySelector('.wm-stage .wm-pins');
    const locate = document.getElementById('eu-find-me');
    if (layer !== currentLayer) firstView = true;
    if (locate) locate.hidden = !(layer && position);
    if (!layer || !position) {
      marker?.remove();
      marker = null;
      if (!layer) currentLayer = null;
      return;
    }
    currentLayer = layer;
    if (!marker || marker.parentNode!==layer) {
      marker = document.createElement('span');
      marker.id = 'eu-player-position';
      marker.setAttribute('aria-label','Your location');
      const label = document.createElement('span');
      label.textContent='You';
      marker.append(label);
      layer.append(marker);
    }
    marker.style.left = position[0]/10000+'%';
    marker.style.top = position[1]/10000+'%';
    if (firstView && layer.dataset.zoom) {
      firstView = false;
      if (!new URLSearchParams(location.search).has('at')) centrePlayer();
    }
  }
  function syncBack() {
    const button = document.getElementById('eu-wiki-back');
    if (!button) return;
    button.hidden = !/^\/wiki(?:\/|$)/.test(location.pathname);
    button.disabled = !canGoBack;
  }
  window.chrome.webview.addEventListener('message', event => {
    if (typeof event.data==='string' && (event.data==='hide' || event.data.startsWith('self:'))) {
      const match = /^self:(\d{1,7}),(\d{1,7})$/.exec(event.data);
      position = match && [+match[1],+match[2]];
      showPosition();
      return;
    }
    if (event.data !== 'back:yes' && event.data !== 'back:no') return;
    canGoBack = event.data === 'back:yes';
    syncBack();
  });
  function install() {
    if (!document.body) return;
    if (!document.getElementById('eu-panel-css')) {
      const css = document.createElement('style');
      css.id='eu-panel-css';
      css.textContent='[data-eu-hidden]{display:none!important} #eu-panel-tabs{height:42px;box-sizing:border-box;display:flex;align-items:stretch;justify-content:center;background:#10283a;color:#a5d1db;border-bottom:1px solid #295469;position:sticky;top:0;z-index:9999;font:600 14px/1 system-ui,sans-serif;letter-spacing:.05em} #eu-panel-tabs a{display:flex;align-items:center;padding:0 23px;color:inherit;text-decoration:none;border-bottom:2px solid transparent} #eu-panel-tabs a:hover,#eu-panel-tabs a:focus-visible{background:#193e50;color:white} #eu-panel-tabs a[aria-current]{color:#73e4e1;border-color:#54d9d2;background:#143548}';
      // Slide the hundreds of map pins as one layer. Drawing them again for every movement is slow on weak graphics cards.
      css.textContent += `
        .wm-pins{will-change:transform}
        #eu-player-position{box-sizing:border-box;position:absolute;width:14px;height:14px;transform:translate(-50%,-50%);border:2px solid white;border-radius:50%;background:#00b8be;box-shadow:0 0 0 2px #0a2730;z-index:5;pointer-events:none}
        #eu-player-position span{position:absolute;left:50%;bottom:17px;transform:translateX(-50%);padding:2px 5px;background:#10283a;color:white;border-radius:2px;font:600 12px/1.2 system-ui,sans-serif}
        #eu-wiki-back,#eu-find-me{position:absolute;left:8px;align-self:center;padding:5px 9px;border:1px solid transparent;border-radius:4px;background:transparent;color:inherit;font:inherit;line-height:1.2;cursor:pointer}
        #eu-find-me:hover,#eu-find-me:focus-visible,#eu-wiki-back:hover:enabled,#eu-wiki-back:focus-visible{color:white;background:#193e50;border-color:#417887}
        #eu-wiki-back:disabled{opacity:.45;cursor:default}
        #eu-wiki-back[hidden],#eu-find-me[hidden]{display:none}
        @media(max-width:440px){#eu-panel-tabs{justify-content:flex-end}#eu-panel-tabs a{padding:0 12px}}
      `;
      document.head.append(css);
    }
    let tabs=document.getElementById('eu-panel-tabs');
    if (!tabs) {
      tabs=document.createElement('nav'); tabs.id='eu-panel-tabs'; tabs.setAttribute('aria-label','ExileUtilities');
      const back=document.createElement('button');
      back.type='button'; back.id='eu-wiki-back'; back.textContent='\u2190 Back';
      back.setAttribute('aria-label','Go back one page');
      back.onclick=()=>window.chrome.webview.postMessage('wiki-back');
      const locate=document.createElement('button');
      locate.type='button'; locate.id='eu-find-me'; locate.textContent='Find me'; locate.hidden=true;
      locate.onclick=centrePlayer;
      tabs.append(back,locate);
      for (const [name,url] of [['World Map','/worldmap'],['Wiki','/wiki']]) {
        const a=document.createElement('a');a.href=url;a.textContent=name;tabs.append(a);
      }
      document.body.prepend(tabs);
    }
    syncBack();
    showPosition();
    for (const a of tabs.querySelectorAll('a')) {
      if(location.pathname.startsWith(path(a))) a.setAttribute('aria-current','page'); else a.removeAttribute('aria-current');
    }
    // Identify site-wide navigation by its destinations. Leave article and map controls alone.
    const links=[...document.querySelectorAll('a[href]')].filter(a=>!tabs.contains(a) && top(a));
    for(const shop of links.filter(a=>/^\/(shop|store|news)(\/|$)/.test(path(a)))) {
      let group=shop.parentElement;
      while(group && group!==document.body && group!==document.documentElement && group.getBoundingClientRect().height<210) {
        if([...group.querySelectorAll('a[href]')].some(a=>path(a)==='/worldmap' || path(a)==='/wiki')) {
          while(group.parentElement && group.parentElement!==document.body && group.parentElement.getBoundingClientRect().height<210 && !group.parentElement.contains(tabs))
            group=group.parentElement;
          hide(group);break;
        }
        group=group.parentElement;
      }
    }
    for(const el of document.querySelectorAll('header,nav,[role="banner"],a,button,[role="button"],span')) {
      if(tabs.contains(el) || !top(el))continue;
      const t=el.textContent.trim().replace(/\s+/g,' ');
      if(!/^(?:english\s*\(usd\)|log\s*in|play\.minebounds\.com)$/i.test(t))continue;
      let group=el;
      while(group.parentElement && group.parentElement!==document.body && group.parentElement.getBoundingClientRect().height<=48 && !group.parentElement.contains(tabs))
        group=group.parentElement;
      hide(group);
    }
  }
  // The page host fills in which supported map mods are installed: none, charted, xaero or both.
  const mapMods = /*EU_MAP_MODS*/'none';
  function pinButtons() {
    if (!/^\/worldmap\/?$/.test(location.pathname)) return;
    for (const card of document.querySelectorAll('.wm-card')) {
      const findCoords = () => [...card.querySelectorAll('p')].find(p=>/^X\s*-?\d+\s*·\s*Y\s*-?\d+\s*·\s*Z\s*-?\d+\s*$/i.test(p.textContent.trim()));
      const coords = findCoords();
      if (!coords || card.querySelector('[data-eu-pin]')) continue;
      const button=document.createElement('button');button.type='button';button.dataset.euPin='';
      button.textContent='Copy & navigate'+({charted:' in Charted',xaero:" in Xaero's"}[mapMods]||'');
      button.style.cssText='display:block;width:100%;margin:8px 0;padding:7px 10px;background:#103740;color:#85eee5;border:1px solid #286367;border-radius:6px;cursor:pointer;font:inherit';
      button.onclick=()=>{
        if (!navigator.userActivation.isActive) return;
        if (mapMods==='none') {
          if (!card.querySelector('[data-eu-map-required]')) {
            const notice=document.createElement('div');
            notice.dataset.euMapRequired='';
            notice.setAttribute('role','status');
            notice.textContent="Install Charted 0.4.2+26.4 or Xaero's Minimap to set a waypoint.";
            button.after(notice);
          }
          return;
        }
        const nums=findCoords()?.textContent.match(/-?\d+/g);
        const name=card.querySelector('h2')?.textContent.trim() || card.getAttribute('aria-label');
        if(name && nums?.length===3) {
          const payload=nums.map(Number).concat(name).join('\t');
          window.open('https://minebounds.com/__exileutilities_waypoint#'+encodeURIComponent(payload),'_blank');
        }
      };
      coords.after(button);
    }
  }
  let pending=false;
  // For items outside the bundled loot catalog, ask the site's live item finder.
  function lookupItem() {
    if(location.pathname.replace(/\/$/,'')!=='/wiki/items')return;
    const params=new URLSearchParams(location.hash.slice(1));
    if(!params.has('eu-item'))return;
    const name=params.get('eu-item').trim(),model=(params.get('model')||'').split('/').pop();
    const norm=s=>s.toLowerCase().normalize('NFKC').replace(/[^\p{L}\p{N}]+/gu,' ').trim();
    const queries=[...new Set([name,model.replace(/_/g,' ')].filter(Boolean))];
    if(!queries.length)return;
    let index=0, attempts=0, lastFill=-1;
    const timer=setInterval(()=>{
      if(++attempts>60 || location.pathname.replace(/\/$/,'')!=='/wiki/items'){clearInterval(timer);return;}
      const field=[...document.querySelectorAll('input')].find(i=>/search.*items/i.test(i.placeholder));
      if(!field)return;
      if(lastFill>=0 && field.value!==queries[index]){clearInterval(timer);return;}
      if(lastFill<0 || attempts-lastFill===5){
        field.value=queries[index];
        field.dispatchEvent(new Event('input',{bubbles:true}));
        if(lastFill<0)lastFill=attempts;
      }
      const links=[...document.querySelectorAll('a[href^="/wiki/items/"]')].filter(a=>a.getClientRects().length);
      const exact=links.filter(a=>{
        const id=path(a).split('/').pop();
        if(model && id===model)return true;
        if(norm(id)===norm(queries[index]))return true;
        const words=document.createTreeWalker(a,NodeFilter.SHOW_TEXT);
        while(words.nextNode())if(norm(words.currentNode.textContent)===norm(queries[index]))return true;
        return false;
      });
      if(exact.length && new Set(exact.map(a=>a.href)).size===1){clearInterval(timer);location.replace(exact[0].href);return;}
      if(attempts-lastFill>=10){
        if(!links.length && index+1<queries.length){index++;lastFill=-1;}
        else clearInterval(timer);
      }
    },150);
  }
  function queue(){if(!pending){pending=true;requestAnimationFrame(()=>{pending=false;install();pinButtons();});}}
  document.addEventListener('DOMContentLoaded',()=>{
    install();pinButtons();lookupItem();
    window.chrome.webview.postMessage('get-location');
    window.chrome.webview.postMessage('get-back-state');
    // Ignore countdown text updates and map tiles; recheck when navigation markup arrives.
    new MutationObserver(records=>{
      if (firstView && records.some(r=>r.type==='attributes' && r.target.matches('.wm-pins'))) showPosition();
      if(records.some(r=>[...r.addedNodes].some(n=>n.nodeType===1 && (n.matches('.wm-pins,.wm-card,header,nav,a,button')||n.querySelector('.wm-pins,.wm-card,header,nav,a[href="/shop"],a[href="/news"]')))))queue();
    }).observe(document.body,{childList:true,subtree:true,attributes:true,attributeFilter:['data-zoom']});
  });
  window.addEventListener('resize',queue);
  window.addEventListener('pageshow',()=>{
    window.chrome.webview.postMessage('get-back-state');
    window.chrome.webview.postMessage('get-location');
  });
  window.addEventListener('popstate',queue);
  window.addEventListener('keydown',e=>{
    if(e.key==='Escape'){e.preventDefault();e.stopImmediatePropagation();window.chrome.webview.postMessage('close');}
  },true);
})();

