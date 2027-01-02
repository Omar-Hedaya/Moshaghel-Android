(() => {
  const REPO = "Omar-Hedaya/Moshaghel-Android";
  const RELEASES_URL = `https://github.com/${REPO}/releases`;
  const API_URL = `https://api.github.com/repos/${REPO}/releases/latest`;
  const FEATURES_URL = "features.json?v=3";

  const versionTextEl = document.getElementById("version-text");
  const downloadCtaEl = document.getElementById("download-cta");
  const downloadCtaLabelEl = document.getElementById("download-cta-label");
  const releaseMetaEl = document.getElementById("release-meta");
  const changelogTagEl = document.getElementById("changelog-tag");
  const changelogLinkEl = document.getElementById("changelog-link");
  const changelogBodyEl = document.getElementById("changelog-body");
  const changelogSubtitleEl = document.getElementById("changelog-subtitle");
  const fullFeaturesListEl = document.getElementById("full-features-list");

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
      apks.find((a) => a.name.toLowerCase().includes("android")) ||
      apks.find((a) => a.name.toLowerCase().includes("arm64-v8a")) ||
      apks[0]
    );
  }

  function cleanAssetLabel(name, tag) {
    if (!name) return tag ? `Moshaghel-${tag}-Android.apk` : "Moshaghel-Android.apk";
    return name.replace(/-arm64-v8a(?=\.apk$)/i, "-Android");
  }

  function renderSafeChangelog(container, rawBody) {
    container.replaceChildren();
    const text = (rawBody || "").replace(/\r\n/g, "\n").trim();
    const hasArabic = /[\u0600-\u06FF]/.test(text);
    if (!text || !hasArabic) {
      const p = document.createElement("p");
      p.textContent = "يتضمن هذا الإصدار تحسينات عامة في الأداء والثبات وإصلاحات للمشاكل لتحسين تجربة المشاهدة.";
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
      // Hide raw auto-generated English commit/PR dump lines
      if (
        /^(\*\*Full Changelog\*\*|##\s*What's Changed|<!--)/i.test(line) ||
        (/^[*-]\s*(feat|fix|chore|docs|refactor|ci)\b/i.test(line) && !/[\u0600-\u06FF]/.test(line)) ||
        (/\b[0-9a-f]{7,40}\b/.test(line) && !/[\u0600-\u06FF]/.test(line))
      ) {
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

  function renderFeatures(container, data) {
    container.replaceChildren();
    const categories = Array.isArray(data?.categories) ? data.categories : [];
    if (categories.length === 0) {
      const p = document.createElement("p");
      p.className = "muted";
      p.textContent = "تعذّر تحميل قائمة المميزات مؤقتاً.";
      container.appendChild(p);
      return;
    }

    for (const category of categories) {
      const group = document.createElement("section");
      group.className = "feature-group";

      const title = document.createElement("h3");
      title.textContent = typeof category.title === "string" ? category.title : "";
      group.appendChild(title);

      const ul = document.createElement("ul");
      const items = Array.isArray(category.items) ? category.items : [];
      for (const itemText of items) {
        if (typeof itemText !== "string") continue;
        const li = document.createElement("li");
        li.textContent = itemText;
        ul.appendChild(li);
      }
      group.appendChild(ul);
      container.appendChild(group);
    }
  }

  function applyFallback(reason) {
    if (versionTextEl) {
      versionTextEl.textContent = "الإصدارات متاحة على GitHub";
    }
    if (downloadCtaEl) {
      downloadCtaEl.href = RELEASES_URL;
    }
    if (downloadCtaLabelEl) {
      downloadCtaLabelEl.textContent = "تحميل مشغّل للأندرويد";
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
      const displayFile = apk ? cleanAssetLabel(apk.name, tag) : "";

      if (downloadCtaEl) {
        downloadCtaEl.href = apk ? apk.browser_download_url : (data.html_url || RELEASES_URL);
      }
      if (downloadCtaLabelEl) {
        downloadCtaLabelEl.textContent = tag !== "Latest"
          ? `تحميل مشغّل للأندرويد (${tag})`
          : "تحميل مشغّل للأندرويد";
      }

      const badgeParts = [tag];
      if (sizeLabel) badgeParts.push(sizeLabel);
      if (dateLabel) badgeParts.push(dateLabel);
      if (versionTextEl) {
        versionTextEl.textContent = badgeParts.join(" • ");
      }

      if (releaseMetaEl && displayFile) {
        const metaParts = [displayFile];
        if (sizeLabel) metaParts.push(sizeLabel);
        metaParts.push("Android");
        releaseMetaEl.textContent = metaParts.join(" • ");
        releaseMetaEl.dir = "ltr";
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

  async function loadFeatures() {
    if (!fullFeaturesListEl) return;
    try {
      const res = await fetch(FEATURES_URL, { cache: "no-store" });
      if (!res.ok) throw new Error("features fetch failed");
      const data = await res.json();
      renderFeatures(fullFeaturesListEl, data);
    } catch {
      fullFeaturesListEl.replaceChildren();
      const p = document.createElement("p");
      p.className = "muted";
      p.textContent = "تعذّر تحميل القائمة الكاملة مؤقتاً. يمكنك الاطلاع على التفاصيل في صفحة GitHub.";
      fullFeaturesListEl.appendChild(p);
    }
  }

  loadLatestRelease();
  loadFeatures();
})();
