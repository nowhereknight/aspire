
(function(){
var cols=document.getElementById('cols'), svg=document.getElementById('links'), NS='http://www.w3.org/2000/svg';
var box=cols.getBoundingClientRect();
svg.setAttribute('width',box.width); svg.setAttribute('height',box.height);
function rel(r){return {l:r.left-box.left,r:r.right-box.left,t:r.top-box.top,b:r.bottom-box.top};}
document.querySelectorAll('tr[data-ref]').forEach(function(tr){
  var from=tr.closest('.tbl'), fr=rel(tr.getBoundingClientRect()), ft=rel(from.getBoundingClientRect());
  tr.getAttribute('data-ref').split(' ').forEach(function(t){
    var to=document.getElementById('t-'+t); if(!to||to===from) return;
    var head=rel(to.querySelector('.th').getBoundingClientRect()), tt=rel(to.getBoundingClientRect());
    var y1=(fr.t+fr.b)/2, y2=(head.t+head.b)/2, x1, x2, c1, c2;
    if (tt.l > ft.r) { x1=ft.r; x2=tt.l; } else if (tt.r < ft.l) { x1=ft.l; x2=tt.r; }
    else { x1=ft.r; x2=tt.r; }
    var dx=Math.max(40,Math.abs(x2-x1)/2);
    c1=x1+(x1===ft.r?dx:-dx); c2=x2+(x2===tt.l?-dx:dx);
    var p=document.createElementNS(NS,'path');
    p.setAttribute('d','M'+x1+','+y1+' C'+c1+','+y1+' '+c2+','+y2+' '+x2+','+y2);
    var emp=(t==='EMPLOYEE');
    var color=getComputedStyle(from).getPropertyValue('--c').trim()||'#1546a8';
    p.setAttribute('fill','none');
    p.setAttribute('stroke',emp?'#b9c3cf':color);
    p.setAttribute('stroke-width',emp?'1':'1.8');
    if(emp) p.setAttribute('stroke-dasharray','4 4');
    p.setAttribute('opacity',emp?'0.55':'0.75');
    svg.appendChild(p);
    var dotEl=document.createElementNS(NS,'circle');
    dotEl.setAttribute('cx',x2); dotEl.setAttribute('cy',y2); dotEl.setAttribute('r',emp?2:3.5);
    dotEl.setAttribute('fill',emp?'#b9c3cf':color); svg.appendChild(dotEl);
  });
});
document.body.setAttribute('data-page-height',Math.ceil(document.documentElement.scrollHeight));
})();
