// Bandeau : menu ☰ sur petit écran, et bandeau collant qui se cache quand on descend
// puis réapparaît dès qu'on remonte.
document.addEventListener("DOMContentLoaded", function () {
  var top = document.querySelector(".top");
  var b = document.querySelector(".burger"), n = document.getElementById("menu");
  function isOpen() { return !!(n && n.classList.contains("is-open")); }
  function set(open) {
    if (!b || !n) return;
    n.classList.toggle("is-open", open);
    b.setAttribute("aria-expanded", open ? "true" : "false");
    b.setAttribute("aria-label", open ? "Fermer le menu" : "Ouvrir le menu");
    b.textContent = open ? "✕" : "☰";
  }
  if (b && n) {
    b.addEventListener("click", function () { set(!isOpen()); });
    n.addEventListener("click", function (e) { if (e.target.closest("a")) set(false); });
    document.addEventListener("keydown", function (e) { if (e.key === "Escape") set(false); });
  }
  if (!top) return;
  var last = window.scrollY, ticking = false;
  function update() {
    var y = window.scrollY, h = top.offsetHeight;
    top.classList.toggle("is-scrolled", y > 4);
    if (isOpen() || y <= h) top.classList.remove("is-hidden");
    else if (y > last + 4) top.classList.add("is-hidden");
    else if (y < last - 4) top.classList.remove("is-hidden");
    last = y; ticking = false;
  }
  window.addEventListener("scroll", function () {
    if (!ticking) { ticking = true; window.requestAnimationFrame(update); }
  }, { passive: true });
  // Un lien vers une ancre fait descendre : on garde le bandeau caché, la section reste lisible.
  top.addEventListener("focusin", function () { top.classList.remove("is-hidden"); });
});

// Vidéo : le lecteur YouTube (sans cookie) remplace l'affiche au clic seulement.
document.addEventListener("click", function (e) {
  var a = e.target.closest && e.target.closest("a.video[data-yt]");
  if (!a || e.ctrlKey || e.metaKey || e.shiftKey) return;
  e.preventDefault();
  var f = document.createElement("iframe");
  f.src = "https://www.youtube-nocookie.com/embed/" + a.getAttribute("data-yt") + "?autoplay=1&rel=0&playsinline=1";
  f.title = "Vidéo de présentation d'AirGive";
  f.allow = "autoplay; encrypted-media; picture-in-picture; fullscreen";
  f.allowFullscreen = true;
  a.replaceWith(Object.assign(document.createElement("div"), { className: "video" }));
  document.querySelector("#video div.video").appendChild(f);
});
