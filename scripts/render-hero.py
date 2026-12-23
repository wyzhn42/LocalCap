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
        "tab_files": "Transcribe files",
        "tab_plugins": "Plugins",
        "tab_settings": "Settings",
        "heading": "Live captions",
        "status_running": "Listening",
        "action": "Stop live captions",
        "current_model": "Current model",
        "model_value": "Nemotron",
        "overlay": "Live caption settings",
        "overlay_value": "Style &amp; lines",
        "resources": "App resource usage",
        "mem_badge": "420 MiB",
        "cpu_badge": "CPU 18%",
        "acceleration": "Hardware acceleration",
        "acceleration_value": "NNAPI + CPU",
    },
    "zh": {
        "title": "LocalCap",
        "subtitle": "Android 设备的离线实时字幕与字幕生成应用。",
        "tab_captions": "实时字幕",
        "tab_files": "字幕识别",
        "tab_plugins": "插件",
        "tab_settings": "设置",
        "heading": "实时字幕",
        "status_running": "正在识别",
        "action": "停止实时字幕",
        "current_model": "当前模型",
        "model_value": "Nemotron",
        "overlay": "实时字幕设置",
        "overlay_value": "外观与行高",
        "resources": "应用占用",
        "mem_badge": "420 MiB",
        "cpu_badge": "CPU 18%",
        "acceleration": "硬件加速",
        "acceleration_value": "NNAPI + CPU",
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
  .group-card {{
    background: #F3EDF7;
    border-radius: 24px;
    overflow: hidden;
    margin-bottom: 16px;
  }}
  .status-body {{
    padding: 22px;
    display: flex;
    flex-direction: column;
    gap: 18px;
  }}
  .status-row {{
    display: flex;
    align-items: center;
    gap: 14px;
  }}
  .status-icon-wrap {{
    width: 40px;
    height: 40px;
    border-radius: 20px;
    background: #EADDFF;
    display: flex;
    align-items: center;
    justify-content: center;
    flex-shrink: 0;
  }}
  .status-text {{
    flex: 1;
    font-size: 19px;
    font-weight: 600;
    color: #1D1B20;
  }}
  .waveform {{
    display: flex;
    align-items: center;
    gap: 4px;
    height: 26px;
  }}
  .wave-bar {{
    width: 4px;
    border-radius: 2px;
    background: #6750A4;
  }}
  .primary-btn {{
    height: 58px;
    border-radius: 29px;
    background: #6750A4;
    color: #FFFFFF;
    display: flex;
    align-items: center;
    justify-content: center;
    gap: 10px;
    font-size: 18px;
    font-weight: 600;
  }}
  .nav-row {{
    display: flex;
    align-items: center;
    padding: 18px 22px;
    gap: 16px;
  }}
  .nav-label {{
    flex: 1;
    font-size: 18px;
    color: #1D1B20;
    font-weight: 400;
  }}
  .nav-value {{
    font-size: 16px;
    color: #49454F;
    font-weight: 500;
  }}
  .nav-value.primary {{
    color: #6750A4;
    font-weight: 600;
  }}
  .divider {{
    height: 1px;
    background: #CAC4D0;
    margin: 0 22px;
    opacity: 0.7;
  }}
  .usage-row {{
    padding: 18px 22px;
    display: flex;
    flex-direction: column;
    gap: 12px;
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
    font-weight: 400;
    margin-left: 4px;
  }}
  .metric-pill {{
    background: #E6E0E9;
    color: #49454F;
    font-size: 13px;
    font-weight: 600;
    padding: 5px 11px;
    border-radius: 12px;
    font-variant-numeric: tabular-nums;
  }}
  .metric-pill.primary {{
    background: #EADDFF;
    color: #21005D;
  }}
  .cpu-track {{
    margin-left: 40px;
    height: 5px;
    border-radius: 3px;
    background: #E6E0E9;
    overflow: hidden;
  }}
  .cpu-fill {{
    width: 18%;
    height: 100%;
    border-radius: 3px;
    background: #6750A4;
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

          <!-- Card 1: Active status + waveform + Stop button -->
          <div class="group-card">
            <div class="status-body">
              <div class="status-row">
                <div class="status-icon-wrap">
                  <svg width="22" height="22" viewBox="0 0 24 24" fill="#6750A4"><path d="M19 4H5a2 2 0 0 0-2 2v12a2 2 0 0 0 2 2h14a2 2 0 0 0 2-2V6a2 2 0 0 0-2-2zm-8 7H9.5v-.5h-2v3h2V13H11v1a1 1 0 0 1-1 1H7a1 1 0 0 1-1-1v-4a1 1 0 0 1 1-1h3a1 1 0 0 1 1 1v1zm7 0h-1.5v-.5h-2v3h2V13H18v1a1 1 0 0 1-1 1h-3a1 1 0 0 1-1-1v-4a1 1 0 0 1 1-1h3a1 1 0 0 1 1 1v1z"/></svg>
                </div>
                <div class="status-text">{status_running}</div>
                <div class="waveform">
                  <div class="wave-bar" style="height: 10px;"></div>
                  <div class="wave-bar" style="height: 22px;"></div>
                  <div class="wave-bar" style="height: 15px;"></div>
                  <div class="wave-bar" style="height: 25px;"></div>
                  <div class="wave-bar" style="height: 12px;"></div>
                </div>
              </div>
              <div class="primary-btn">
                <svg width="22" height="22" viewBox="0 0 24 24" fill="#FFFFFF"><path d="M12 2a10 10 0 1 0 0 20 10 10 0 0 0 0-20zm3 13H9V9h6v6z"/></svg>
                <span>{action}</span>
              </div>
            </div>
          </div>

          <!-- Card 2: Grouped config (Current model + Live caption settings) -->
          <div class="group-card">
            <div class="nav-row">
              <svg width="24" height="24" viewBox="0 0 24 24" fill="#49454F"><path d="M4 8h4V4H4v4zm6 12h4v-4h-4v4zm-6 0h4v-4H4v4zm0-6h4v-4H4v4zm6 0h4v-4h-4v4zm6-10v4h4V4h-4zm-6 4h4V4h-4v4zm6 6h4v-4h-4v4zm0 6h4v-4h-4v4z"/></svg>
              <div class="nav-label">{current_model}</div>
              <div class="nav-value">{model_value}</div>
              <svg width="20" height="20" viewBox="0 0 24 24" fill="#49454F"><path d="M10 6 8.59 7.41 13.17 12l-4.58 4.59L10 18l6-6z"/></svg>
            </div>
            <div class="divider"></div>
            <div class="nav-row">
              <svg width="24" height="24" viewBox="0 0 24 24" fill="#49454F"><path d="M3 17v2h6v-2H3zM3 5v2h10V5H3zm10 16v-2h8v-2h-8v-2h-2v6h2zM7 9v2H3v2h4v2h2V9H7zm14 4v-2H11v2h10zm-6-4h2V7h4V5h-4V3h-2v6z"/></svg>
              <div class="nav-label">{overlay}</div>
              <div class="nav-value">{overlay_value}</div>
              <svg width="20" height="20" viewBox="0 0 24 24" fill="#49454F"><path d="M10 6 8.59 7.41 13.17 12l-4.58 4.59L10 18l6-6z"/></svg>
            </div>
          </div>

          <!-- Card 3: Grouped runtime status (App resource usage + CPU bar + Hardware acceleration) -->
          <div class="group-card">
            <div class="usage-row">
              <div class="usage-top">
                <svg width="24" height="24" viewBox="0 0 24 24" fill="#49454F"><path d="M15 9H9v6h6V9zm-2 4h-2v-2h2v2zm8-2V9h-2V7c0-1.1-.9-2-2-2h-2V3h-2v2h-2V3H9v2H7c-1.1 0-2 .9-2 2v2H3v2h2v2H3v2h2v2c0 1.1.9 2 2 2h2v2h2v-2h2v2h2v-2h2c1.1 0 2-.9 2-2v-2h2v-2h-2v-2h2zm-4 6H7V7h10v10z"/></svg>
                <div class="usage-label">{resources}</div>
                <div class="metric-pill">{mem_badge}</div>
                <div class="metric-pill primary">{cpu_badge}</div>
              </div>
              <div class="cpu-track"><div class="cpu-fill"></div></div>
            </div>
            <div class="divider"></div>
            <div class="nav-row">
              <svg width="24" height="24" viewBox="0 0 24 24" fill="#6750A4"><path d="M7 2v11h3v9l7-12h-4l4-8z"/></svg>
              <div class="nav-label">{acceleration}</div>
              <div class="nav-value primary">{acceleration_value}</div>
              <svg width="20" height="20" viewBox="0 0 24 24" fill="#49454F"><path d="M10 6 8.59 7.41 13.17 12l-4.58 4.59L10 18l6-6z"/></svg>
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
