// Manhwa Reader: formas do M3E, tema claro/escuro e dados da última versão no GitHub.
(() => {
  const REPO = "Uncountry-man/manhwa-reader";
  const root = document.documentElement;

  // ---------- tema ----------
  const media = matchMedia("(prefers-color-scheme: dark)");
  const saved = localStorage.getItem("tema");
  const apply = (t) => {
    root.dataset.theme = t;
    const btn = document.querySelector("#tema .ms");
    if (btn) btn.textContent = t === "dark" ? "light_mode" : "dark_mode";
    document.querySelectorAll('meta[name="theme-color"]').forEach((m) => (m.content = t === "dark" ? "#141218" : "#FEF7FF"));
  };
  apply(saved || (media.matches ? "dark" : "light"));
  media.addEventListener("change", (e) => { if (!localStorage.getItem("tema")) apply(e.matches ? "dark" : "light"); });
  document.getElementById("tema").addEventListener("click", () => {
    const t = root.dataset.theme === "dark" ? "light" : "dark";
    localStorage.setItem("tema", t);
    apply(t);
  });

  // ---------- formas (cookie, flor…) ----------
  const shape = (n, a, steps = 180) => {
    let d = "";
    for (let i = 0; i < steps; i++) {
      const t = (2 * Math.PI * i) / steps;
      const r = 50 * (1 - a + a * Math.cos(n * t));
      d += (i ? "L" : "M") + (50 + r * Math.cos(t - Math.PI / 2)).toFixed(2) + "," + (50 + r * Math.sin(t - Math.PI / 2)).toFixed(2);
    }
    return d + "Z";
  };
  document.querySelectorAll("path[data-shape]").forEach((p) => {
    const [n, a] = p.dataset.shape.split(",").map(Number);
    p.setAttribute("d", shape(n, a));
  });
  const masks = { "shape-cookie": [9, 0.08], "shape-flower": [6, 0.14], "shape-cookie4": [4, 0.1] };
  for (const [cls, [n, a]] of Object.entries(masks)) {
    const url = `url("data:image/svg+xml,${encodeURIComponent(`<svg xmlns='http://www.w3.org/2000/svg' viewBox='0 0 100 100'><path d='${shape(n, a, 120)}'/></svg>`)}")`;
    document.querySelectorAll("." + cls).forEach((el) => {
      el.style.webkitMaskImage = url;
      el.style.maskImage = url;
    });
  }

  // ---------- entrada ao rolar ----------
  const io = new IntersectionObserver((entries) => {
    entries.forEach((e) => { if (e.isIntersecting) { e.target.classList.add("in"); io.unobserve(e.target); } });
  }, { threshold: 0.12 });
  document.querySelectorAll(".section-title, .section-sub, .card, .step, .gallery figure, .faq details, .final").forEach((el, i) => {
    el.classList.add("reveal");
    el.style.transitionDelay = (i % 4) * 60 + "ms";
    io.observe(el);
  });

  // ---------- última versão ----------
  const esc = (s) => s.replace(/[&<>"]/g, (c) => ({ "&": "&amp;", "<": "&lt;", ">": "&gt;", '"': "&quot;" }[c]));
  const inline = (s) => esc(s).replace(/\*\*(.+?)\*\*/g, "<strong>$1</strong>").replace(/`(.+?)`/g, "<code>$1</code>");
  const markdown = (md) => {
    let html = "", list = false;
    for (const raw of md.split(/\r?\n/)) {
      const line = raw.trim();
      const item = line.match(/^[-*]\s+(.*)/);
      if (!item && list) { html += "</ul>"; list = false; }
      if (item) { if (!list) { html += "<ul>"; list = true; } html += `<li>${inline(item[1])}</li>`; }
      else if (/^#{1,6}\s/.test(line)) html += `<h3>${inline(line.replace(/^#+\s*/, ""))}</h3>`;
      else if (line) html += `<p>${inline(line)}</p>`;
    }
    return html + (list ? "</ul>" : "");
  };
  const mb = (b) => (b / 1048576).toFixed(0) + " MB";
  const fmtDate = (s) => new Date(s).toLocaleDateString("pt-BR", { day: "numeric", month: "long", year: "numeric" });

  fetch(`https://api.github.com/repos/${REPO}/releases/latest`, { headers: { Accept: "application/vnd.github+json" } })
    .then((r) => (r.ok ? r.json() : Promise.reject(r.status)))
    .then((rel) => {
      const v = rel.tag_name.replace(/^v/, "");
      const apk = rel.assets.find((a) => a.name === "ManhwaReader.apk") || rel.assets.find((a) => a.name.endsWith(".apk"));
      if (apk) {
        document.querySelectorAll('a[href$="ManhwaReader.apk"]').forEach((a) => (a.href = apk.browser_download_url));
        document.getElementById("baixar-info").textContent = `Versão ${v} · ${mb(apk.size)}`;
        document.querySelectorAll(".baixar-info2").forEach((e) => (e.textContent = `Versão ${v} · ${mb(apk.size)}`));
      }
      document.getElementById("versao").textContent = `Versão ${v} · ${fmtDate(rel.published_at)}`;
      document.getElementById("notas").innerHTML = markdown(rel.body || "") || '<p class="muted">Sem notas nesta versão.</p>';
      document.getElementById("notas-link").href = rel.html_url;
    })
    .catch(() => {
      document.getElementById("notas").innerHTML = '<p class="muted">Não deu para carregar as novidades agora. Veja no GitHub.</p>';
    });
})();
