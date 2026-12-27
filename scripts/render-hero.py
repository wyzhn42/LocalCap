#!/usr/bin/env python3
"""Render localized LocalCap README hero images (1440x1020) matching the current Material 3 UI."""

import argparse
from pathlib import Path
from playwright.sync_api import sync_playwright

STRINGS = {
    "en": {
        "title": "LocalCap",
        "subtitle": "An Offline Captions & Subtitles App for Android Devices.",
        "tab_captions": "Live captions",
        "tab_files": "File subtitles",
        "tab_plugins": "Plugins",
        "tab_settings": "Settings",
        "heading": "Live captions",
        "status_running": "Captions on",
        "current_model": "Current model",
        "model_value": "Nemotron",
        "overlay": "Live caption settings",
        "overlay_value": "Appearance",
        "resources": "App resource usage",
        "mem_label": "RAM",
        "mem_value": "420 MB",
        "cpu_label": "CPU",
        "cpu_value": "18%",
        "acceleration": "Hardware acceleration",
        "acceleration_value": "NNAPI",
    },
    "zh": {
        "title": "LocalCap",
        "subtitle": "Android 设备的离线实时字幕与字幕生成应用。",
        "tab_captions": "实时字幕",
        "tab_files": "文件字幕",
        "tab_plugins": "插件",
        "tab_settings": "设置",
        "heading": "实时字幕",
        "status_running": "字幕已开启",
        "current_model": "当前模型",
        "model_value": "Nemotron",
        "overlay": "实时字幕设置",
        "overlay_value": "浮窗外观",
        "resources": "应用占用",
        "mem_label": "内存",
        "mem_value": "420 MB",
        "cpu_label": "CPU",
        "cpu_value": "18%",
        "acceleration": "硬件加速",
        "acceleration_value": "NNAPI",
    },
}

HTML_TEMPLATE = """<!doctype html>
<html>
<head>
<meta charset="utf-8" />
<style>
  * {{ box-sizing: border-box; margin: 0; padding: 0; }}
  body {{
    width: 1440px;
    height: 1020px;
    background: #EAE8F0;
    font-family: "Noto Sans", "Noto Sans CJK SC", "Segoe UI", Roboto, "Helvetica Neue", Arial, sans-serif;
    display: flex;
    flex-direction: column;
    align-items: center;
    padding-top: 44px;
    color: #1D1B20;
  }}
  .hero-title {{
    font-size: 62px;
    font-weight: 800;
    color: #21153D;
    letter-spacing: -0.5px;
    line-height: 1.1;
  }}
  .hero-sub {{
    margin-top: 12px;
    font-size: 26px;
    font-weight: 400;
    color: #49454F;
  }}
  .tablet {{
    margin-top: 32px;
    width: 1180px;
    height: 760px;
    background: #FEF7FF;
    border-radius: 16px;
    box-shadow: 0 6px 24px rgba(33, 21, 61, 0.08);
    display: flex;
    flex-direction: column;
    overflow: hidden;
  }}
  .topbar {{
    height: 64px;
    padding: 0 28px;
    display: flex;
    align-items: center;
    gap: 12px;
  }}
  .app-icon {{
    width: 28px;
    height: 28px;
    border-radius: 8px;
    background: linear-gradient(135deg, #6750A4, #4F378B);
    display: flex;
    align-items: center;
    justify-content: center;
  }}
  .app-name {{
    font-size: 22px;
    font-weight: 600;
    color: #1D1B20;
  }}
  .body-row {{
    flex: 1;
    display: flex;
    padding: 4px 24px 24px 12px;
  }}
  .rail {{
    width: 116px;
    display: flex;
    flex-direction: column;
    align-items: center;
    padding-top: 16px;
    gap: 24px;
  }}
  .rail-item {{
    display: flex;
    flex-direction: column;
    align-items: center;
    gap: 6px;
    width: 100%;
    text-align: center;
  }}
  .rail-pill {{
    width: 64px;
    height: 36px;
    border-radius: 18px;
    display: flex;
    align-items: center;
    justify-content: center;
  }}
  .rail-item.active .rail-pill {{
    background: #E8DEF8;
  }}
  .rail-label {{
    font-size: 13px;
    color: #49454F;
    font-weight: 500;
    line-height: 1.2;
  }}
  .rail-item.active .rail-label {{
    color: #1D192B;
    font-weight: 600;
  }}
  .content-wrap {{
    flex: 1;
    display: flex;
    justify-content: center;
    padding-top: 16px;
  }}
  .content {{
    width: 660px;
    display: flex;
    flex-direction: column;
  }}
  .page-heading {{
    font-size: 36px;
    font-weight: 700;
    color: #1D1B20;
    margin-bottom: 22px;
  }}
  .hero-action {{
    background: #6750A4;
    color: #FFFFFF;
    border-radius: 32px;
    min-height: 124px;
    padding: 28px 26px 28px 30px;
    display: flex;
    align-items: center;
    justify-content: space-between;
    gap: 18px;
    margin-bottom: 18px;
  }}
  .hero-action-title {{
    font-size: 28px;
    font-weight: 800;
    letter-spacing: -0.3px;
  }}
  .hero-action-right {{
    display: flex;
    align-items: center;
    gap: 18px;
  }}
  .waveform {{
    display: flex;
    align-items: center;
    gap: 4px;
    height: 28px;
  }}
  .wave-bar {{
    width: 4px;
    border-radius: 2px;
    background: #FFFFFF;
  }}
  .hero-circle {{
    width: 62px;
    height: 62px;
    border-radius: 31px;
    background: #FFFFFF;
    display: flex;
    align-items: center;
    justify-content: center;
  }}
  .req-card {{
    background: #F3EDF7;
    border-radius: 24px;
    overflow: hidden;
    margin-bottom: 16px;
  }}
  .sec-card {{
    background: #F3EDF7;
    border-radius: 24px;
    overflow: hidden;
    margin-bottom: 16px;
  }}
  .nav-row {{
    display: flex;
    align-items: center;
    padding: 18px 22px;
    gap: 16px;
  }}
  .nav-row.compact {{
    padding: 17px 22px;
  }}
  .nav-label {{
    flex: 1;
    font-size: 18px;
    color: #1D1B20;
    font-weight: 500;
  }}
  .nav-label.muted {{
    font-size: 18px;
    color: #1D1B20;
    font-weight: 500;
  }}
  .nav-value {{
    font-size: 16px;
    color: #49454F;
    font-weight: 500;
  }}
  .nav-value.strong {{
    color: #1D1B20;
  }}
  .nav-value.primary {{
    color: #6750A4;
    font-weight: 600;
  }}
  .seg-group {{
    display: flex;
    flex-direction: column;
    gap: 4px;
  }}
  .seg-top {{
    background: #F3EDF7;
    border-radius: 24px 24px 8px 8px;
    padding: 16px 22px 16px;
    display: flex;
    flex-direction: column;
    gap: 12px;
  }}
  .seg-bot {{
    background: #F3EDF7;
    border-radius: 8px 8px 24px 24px;
    overflow: hidden;
  }}
  .usage-top {{
    display: flex;
    align-items: center;
    gap: 12px;
  }}
  .usage-label {{
    flex: 1;
    font-size: 18px;
    color: #1D1B20;
    font-weight: 500;
    margin-left: 4px;
  }}
  .metric-grid {{
    display: grid;
    grid-template-columns: 1fr 1fr;
    gap: 12px;
  }}
  .metric-tile {{
    background: #F7F2FA;
    border-radius: 16px;
    padding: 11px 14px 10px;
    display: flex;
    flex-direction: column;
  }}
  .metric-tile-top {{
    display: flex;
    align-items: center;
    justify-content: space-between;
  }}
  .metric-k {{
    font-size: 13px;
    color: #49454F;
    font-weight: 500;
  }}
  .metric-v {{
    font-size: 21px;
    color: #1D1B20;
    font-weight: 700;
    margin-top: 2px;
    font-variant-numeric: tabular-nums;
  }}
  .spark-wrap {{
    margin-top: 6px;
    height: 26px;
  }}
  svg {{ display: block; flex-shrink: 0; }}
</style>
</head>
<body>
  <div class="hero-title">{title}</div>
  <div class="hero-sub">{subtitle}</div>

  <div class="tablet">
    <div class="topbar">
      <div class="app-icon">
        <svg width="16" height="16" viewBox="0 0 24 24" fill="#FFFFFF"><path d="M19 4H5a2 2 0 0 0-2 2v12a2 2 0 0 0 2 2h14a2 2 0 0 0 2-2V6a2 2 0 0 0-2-2zm-8 7H9.5v-.5h-2v3h2V13H11v1a1 1 0 0 1-1 1H7a1 1 0 0 1-1-1v-4a1 1 0 0 1 1-1h3a1 1 0 0 1 1 1v1zm7 0h-1.5v-.5h-2v3h2V13H18v1a1 1 0 0 1-1 1h-3a1 1 0 0 1-1-1v-4a1 1 0 0 1 1-1h3a1 1 0 0 1 1 1v1z"/></svg>
      </div>
      <div class="app-name">{title}</div>
    </div>

    <div class="body-row">
      <div class="rail">
        <div class="rail-item active">
          <div class="rail-pill">
            <svg width="22" height="22" viewBox="0 0 24 24" fill="#1D192B"><path d="M19 4H5a2 2 0 0 0-2 2v12a2 2 0 0 0 2 2h14a2 2 0 0 0 2-2V6a2 2 0 0 0-2-2zm-8 7H9.5v-.5h-2v3h2V13H11v1a1 1 0 0 1-1 1H7a1 1 0 0 1-1-1v-4a1 1 0 0 1 1-1h3a1 1 0 0 1 1 1v1zm7 0h-1.5v-.5h-2v3h2V13H18v1a1 1 0 0 1-1 1h-3a1 1 0 0 1-1-1v-4a1 1 0 0 1 1-1h3a1 1 0 0 1 1 1v1z"/></svg>
          </div>
          <div class="rail-label">{tab_captions}</div>
        </div>
        <div class="rail-item">
          <div class="rail-pill">
            <svg width="22" height="22" viewBox="0 0 24 24" fill="#49454F"><path d="M14 2H6a2 2 0 0 0-2 2v16a2 2 0 0 0 2 2h12a2 2 0 0 0 2-2V8l-6-6zm2 16H8v-2h8v2zm0-4H8v-2h8v2zm-3-5V3.5L18.5 9H13z"/></svg>
          </div>
          <div class="rail-label">{tab_files}</div>
        </div>
        <div class="rail-item">
          <div class="rail-pill">
            <svg width="22" height="22" viewBox="0 0 24 24" fill="#49454F"><path d="M4 8h4V4H4v4zm6 12h4v-4h-4v4zm-6 0h4v-4H4v4zm0-6h4v-4H4v4zm6 0h4v-4h-4v4zm6-10v4h4V4h-4zm-6 4h4V4h-4v4zm6 6h4v-4h-4v4zm0 6h4v-4h-4v4z"/></svg>
          </div>
          <div class="rail-label">{tab_plugins}</div>
        </div>
        <div class="rail-item">
          <div class="rail-pill">
            <svg width="22" height="22" viewBox="0 0 24 24" fill="#49454F"><path d="M19.14 12.94c.04-.31.06-.63.06-.94s-.02-.63-.06-.94l2.03-1.58a.5.5 0 0 0 .12-.61l-1.92-3.32a.5.5 0 0 0-.59-.22l-2.39.96a7.05 7.05 0 0 0-1.62-.94l-.36-2.54a.484.484 0 0 0-.48-.41h-3.84c-.24 0-.43.17-.47.41l-.36 2.54c-.59.24-1.13.57-1.62.94l-2.39-.96a.49.49 0 0 0-.59.22L2.74 8.87c-.12.21-.08.47.12.61l2.03 1.58c-.04.31-.06.63-.06.94s.02.63.06.94l-2.03 1.58a.5.5 0 0 0-.12.61l1.92 3.32c.12.22.37.29.59.22l2.39-.96c.5.38 1.03.7 1.62.94l.36 2.54c.05.24.24.41.48.41h3.84c.24 0 .44-.17.47-.41l.36-2.54c.59-.24 1.13-.56 1.62-.94l2.39.96c.22.08.47 0 .59-.22l1.92-3.32c.12-.22.07-.47-.12-.61l-2.01-1.58zM12 15.6A3.6 3.6 0 1 1 12 8.4a3.6 3.6 0 0 1 0 7.2z"/></svg>
          </div>
          <div class="rail-label">{tab_settings}</div>
        </div>
      </div>

      <div class="content-wrap">
        <div class="content">
          <div class="page-heading">{heading}</div>

          <!-- Card 1: Whole-card primary action (active running state) -->
          <div class="hero-action">
            <div class="hero-action-title">{status_running}</div>
            <div class="hero-action-right">
              <div class="waveform">
                <div class="wave-bar" style="height: 11px;"></div>
                <div class="wave-bar" style="height: 23px;"></div>
                <div class="wave-bar" style="height: 16px;"></div>
                <div class="wave-bar" style="height: 26px;"></div>
                <div class="wave-bar" style="height: 12px;"></div>
              </div>
              <div class="hero-circle">
                <svg width="24" height="24" viewBox="0 0 24 24" fill="#6750A4"><rect x="6" y="6" width="12" height="12" rx="2"/></svg>
              </div>
            </div>
          </div>

          <!-- Card 2: Current Model card -->
          <div class="req-card">
            <div class="nav-row">
              <svg width="24" height="24" viewBox="0 0 24 24" fill="#6750A4"><path d="M4 8h4V4H4v4zm6 12h4v-4h-4v4zm-6 0h4v-4H4v4zm0-6h4v-4H4v4zm6 0h4v-4h-4v4zm6-10v4h4V4h-4zm-6 4h4V4h-4v4zm6 6h4v-4h-4v4zm0 6h4v-4h-4v4z"/></svg>
              <div class="nav-label">{current_model}</div>
              <div class="nav-value strong">{model_value}</div>
              <svg width="20" height="20" viewBox="0 0 24 24" fill="#49454F"><path d="M10 6 8.59 7.41 13.17 12l-4.58 4.59L10 18l6-6z"/></svg>
            </div>
          </div>

          <!-- Card 3: Live Caption Settings card -->
          <div class="sec-card">
            <div class="nav-row compact">
              <svg width="22" height="22" viewBox="0 0 24 24" fill="#49454F"><path d="M3 17v2h6v-2H3zM3 5v2h10V5H3zm10 16v-2h8v-2h-8v-2h-2v6h2zM7 9v2H3v2h4v2h2V9H7zm14 4v-2H11v2h10zm-6-4h2V7h4V5h-4V3h-2v6z"/></svg>
              <div class="nav-label muted">{overlay}</div>
              <div class="nav-value">{overlay_value}</div>
              <svg width="20" height="20" viewBox="0 0 24 24" fill="#49454F"><path d="M10 6 8.59 7.41 13.17 12l-4.58 4.59L10 18l6-6z"/></svg>
            </div>
          </div>

          <!-- Card 4: M3 Expressive Segmented Runtime Group (Scheme D) -->
          <div class="seg-group">
            <div class="seg-top">
              <div class="usage-top">
                <svg width="22" height="22" viewBox="0 0 24 24" fill="#49454F"><path d="M15 9H9v6h6V9zm-2 4h-2v-2h2v2zm8-2V9h-2V7c0-1.1-.9-2-2-2h-2V3h-2v2h-2V3H9v2H7c-1.1 0-2 .9-2 2v2H3v2h2v2H3v2h2v2c0 1.1.9 2 2 2h2v2h2v-2h2v2h2v-2h2c1.1 0 2-.9 2-2v-2h2v-2h-2v-2h2zm-4 6H7V7h10v10z"/></svg>
                <div class="usage-label">{resources}</div>
              </div>
              <div class="metric-grid">
                <div class="metric-tile">
                  <div class="metric-k">{mem_label}</div>
                  <div class="metric-v">{mem_value}</div>
                  <div class="spark-wrap">
                    <svg width="100%" height="26" viewBox="0 0 240 26" preserveAspectRatio="none">
                      <defs>
                        <linearGradient id="mg" x1="0" y1="0" x2="0" y2="1">
                          <stop offset="0%" stop-color="#6750A4" stop-opacity="0.22"/>
                          <stop offset="100%" stop-color="#6750A4" stop-opacity="0.02"/>
                        </linearGradient>
                      </defs>
                      <path d="M0 18 C32 17, 56 15, 86 14 C118 13, 148 11, 182 10 C205 9, 224 10, 236 9 L236 26 L0 26 Z" fill="url(#mg)"/>
                      <path d="M0 18 C32 17, 56 15, 86 14 C118 13, 148 11, 182 10 C205 9, 224 10, 236 9" fill="none" stroke="#6750A4" stroke-width="2.2" stroke-linecap="round"/>
                      <circle cx="236" cy="9" r="3" fill="#6750A4"/>
                    </svg>
                  </div>
                </div>
                <div class="metric-tile">
                  <div class="metric-tile-top">
                    <div>
                      <div class="metric-k">{cpu_label}</div>
                      <div class="metric-v">{cpu_value}</div>
                    </div>
                    <svg width="28" height="28" viewBox="0 0 28 28">
                      <circle cx="14" cy="14" r="11" fill="none" stroke="#E6E0E9" stroke-width="3.2"/>
                      <circle cx="14" cy="14" r="11" fill="none" stroke="#6750A4" stroke-width="3.2" stroke-dasharray="69.1" stroke-dashoffset="54" stroke-linecap="round" transform="rotate(-90 14 14)"/>
                    </svg>
                  </div>
                  <div class="spark-wrap">
                    <svg width="100%" height="26" viewBox="0 0 240 26" preserveAspectRatio="none">
                      <defs>
                        <linearGradient id="cg" x1="0" y1="0" x2="0" y2="1">
                          <stop offset="0%" stop-color="#6750A4" stop-opacity="0.22"/>
                          <stop offset="100%" stop-color="#6750A4" stop-opacity="0.02"/>
                        </linearGradient>
                      </defs>
                      <path d="M0 21 C34 20, 62 14, 96 16 C128 18, 160 10, 194 13 C214 15, 226 11, 236 12 L236 26 L0 26 Z" fill="url(#cg)"/>
                      <path d="M0 21 C34 20, 62 14, 96 16 C128 18, 160 10, 194 13 C214 15, 226 11, 236 12" fill="none" stroke="#6750A4" stroke-width="2.2" stroke-linecap="round"/>
                      <circle cx="236" cy="12" r="3" fill="#6750A4"/>
                    </svg>
                  </div>
                </div>
              </div>
            </div>
            <div class="seg-bot">
              <div class="nav-row compact">
                <svg width="22" height="22" viewBox="0 0 24 24" fill="#6750A4"><path d="M7 2v11h3v9l7-12h-4l4-8z"/></svg>
                <div class="nav-label muted">{acceleration}</div>
                <div class="nav-value primary">{acceleration_value}</div>
                <svg width="20" height="20" viewBox="0 0 24 24" fill="#49454F"><path d="M10 6 8.59 7.41 13.17 12l-4.58 4.59L10 18l6-6z"/></svg>
              </div>
            </div>
          </div>
        </div>
      </div>
    </div>
  </div>
</body>
</html>
"""


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("--lang", choices=("en", "zh"), default="en")
    parser.add_argument("--out", required=True)
    args = parser.parse_args()

    html = HTML_TEMPLATE.format(**STRINGS[args.lang])
    out = Path(args.out)
    out.parent.mkdir(parents=True, exist_ok=True)
    with sync_playwright() as p:
        browser = p.chromium.launch()
        page = browser.new_page(viewport={"width": 1440, "height": 1020})
        page.set_content(html, wait_until="networkidle")
        page.screenshot(path=str(out))
        browser.close()
    print(f"Rendered {out}")


if __name__ == "__main__":
    main()
