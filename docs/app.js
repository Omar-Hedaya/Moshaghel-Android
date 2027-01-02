(() => {
  const REPO = "Omar-Hedaya/Moshaghel-Android";
  const RELEASES_URL = `https://github.com/${REPO}/releases`;
  const API_URL = `https://api.github.com/repos/${REPO}/releases/latest`;

  const versionTextEl = document.getElementById("version-text");
  const downloadCtaEl = document.getElementById("download-cta");
  const releaseMetaEl = document.getElementById("release-meta");
  const changelogTagEl = document.getElementById("changelog-tag");
  const changelogLinkEl = document.getElementById("changelog-link");
  const changelogBodyEl = document.getElementById("changelog-body");
  const changelogSubtitleEl = document.getElementById("changelog-subtitle");

  function formatBytes(bytes) {
    if (!Number.isFinite(bytes) || bytes <= 0) return "";
    const mb = bytes / (1024 * 1024);
    return `${mb.toFixed(1)} MB`;
  }

  function formatArabicDate(isoDate) {
    if (!isoDate) return "";
    const date = new Date(isoDate);
    if (Number.isNaN(date.getTime())) return "";
    try {
      return new Intl.DateTimeFormat("ar-EG", {
        year: "numeric",
        month: "long",
        day: "numeric",
      }).format(date);
    } catch {
      return date.toISOString().slice(0, 10);
    }
  }

  function pickApkAsset(assets) {
    if (!Array.isArray(assets)) return null;
    const apks = assets.filter(
      (a) =>
        a &&
        typeof a.name === "string" &&
        a.name.toLowerCase().endsWith(".apk") &&
        typeof a.browser_download_url === "string"
    );
    if (apks.length === 0) return null;
    return (
      apks.find((a) => a.name.toLowerCase().includes("arm64-v8a")) || apks[0]
    );
  }

  function renderSafeChangelog(container, rawBody) {
    container.replaceChildren();
    const text = (rawBody || "").replace(/\r\n/g, "\n").trim();
    if (!text) {
      const p = document.createElement("p");
      p.className = "muted";
      p.textContent = "لا توجد ملاحظات تفصيلية لهذا الإصدار. يمكنك الاطلاع على التغييرات الكاملة على GitHub.";
      container.appendChild(p);
      return;
    }

    const lines = text.split("\n").slice(0, 60);
    let currentList = null;

    const flushList = () => {
      if (currentList) {
        container.appendChild(currentList);
        currentList = null;
      }
    };

    for (const rawLine of lines) {
      const line = rawLine.trim();
      if (!line) {
        flushList();
        continue;
      }

      if (/^#{1,4}\s+/.test(line)) {
        flushList();
        const heading = document.createElement("h4");
        heading.textContent = line.replace(/^#{1,4}\s+/, "");
        container.appendChild(heading);
        continue;
      }

      if (/^[-*•]\s+/.test(line)) {
        if (!currentList) {
          currentList = document.createElement("ul");
        }
        const li = document.createElement("li");
        li.textContent = line.replace(/^[-*•]\s+/, "");
        currentList.appendChild(li);
        continue;
      }

      flushList();
      const p = document.createElement("p");
      p.textContent = line;
      container.appendChild(p);
    }

    flushList();
  }

  function applyFallback(reason) {
    if (versionTextEl) {
      versionTextEl.textContent = "الإصدارات متاحة على GitHub";
    }
    if (downloadCtaEl) {
      downloadCtaEl.href = RELEASES_URL;
    }
    if (changelogLinkEl) {
      changelogLinkEl.href = RELEASES_URL;
    }
    if (changelogSubtitleEl && reason) {
      changelogSubtitleEl.textContent = reason;
    }
    if (changelogBodyEl) {
      changelogBodyEl.replaceChildren();
      const p = document.createElement("p");
      p.className = "muted";
      p.textContent = "تعذّر جلب تفاصيل آخر إصدار مؤقتاً من GitHub API. اضغط على «عرض كل الإصدارات» لفتح صفحة التحميل الرسمية مباشرةً.";
      changelogBodyEl.appendChild(p);
    }
  }

  async function loadLatestRelease() {
    try {
      const res = await fetch(API_URL, {
        cache: "no-store",
        headers: { Accept: "application/vnd.github+json" },
      });
      if (!res.ok) {
        applyFallback("عرض رابط الإصدارات المباشر (تم تجاوز حد GitHub API مؤقتاً).");
        return;
      }

      const data = await res.json();
      const tag = typeof data.tag_name === "string" ? data.tag_name : "Latest";
      const dateLabel = formatArabicDate(data.published_at);
      const apk = pickApkAsset(data.assets);
      const sizeLabel = apk ? formatBytes(apk.size) : "";

      if (downloadCtaEl) {
        downloadCtaEl.href = apk ? apk.browser_download_url : (data.html_url || RELEASES_URL);
      }

      const badgeParts = [tag];
      if (sizeLabel) badgeParts.push(sizeLabel);
      if (dateLabel) badgeParts.push(dateLabel);
      if (versionTextEl) {
        versionTextEl.textContent = badgeParts.join(" • ");
      }

      if (releaseMetaEl && apk) {
        releaseMetaEl.textContent = `ملف التحميل: ${apk.name}${sizeLabel ? ` (${sizeLabel})` : ""} • مجاني وبدون إعلانات`;
      }

      if (changelogTagEl) {
        changelogTagEl.textContent = tag;
      }
      if (changelogLinkEl) {
        changelogLinkEl.href = typeof data.html_url === "string" ? data.html_url : RELEASES_URL;
      }
      if (changelogSubtitleEl && dateLabel) {
        changelogSubtitleEl.textContent = `صدر في ${dateLabel}`;
      }
      if (changelogBodyEl) {
        renderSafeChangelog(changelogBodyEl, data.body);
      }
    } catch {
      applyFallback();
    }
  }

  loadLatestRelease();
})();
