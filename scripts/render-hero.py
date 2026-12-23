#!/usr/bin/env python3
"""Render localized LocalCap README hero images (1440x1020) via Playwright."""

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
        "status_off": "Captions off",
        "start": "Start live captions",
        "overlay": "Live caption settings",
        "dashboard": "Recognition status",
        "current_model": "Current model",
        "model_value": "Nemotron",
        "resources": "App resource usage",
        "resources_value": "No data",
        "acceleration": "Hardware acceleration",
        "acceleration_value": "Not applicable",
    },
    "zh": {
        "title": "LocalCap",
        "subtitle": "Android 离线实时字幕与 SRT 字幕生成",
        "tab_captions": "实时字幕",
        "tab_files": "字幕识别",
        "tab_plugins": "插件",
        "tab_settings": "设置",
        "heading": "实时字幕",
        "status_off": "字幕已关闭",
        "start": "开始实时字幕",
        "overlay": "实时字幕设置",
        "dashboard": "运行状态",
        "current_model": "当前模型",
        "model_value": "Nemotron",
        "resources": "应用占用",
        "resources_value": "暂无数据",
        "acceleration": "硬件加速",
        "acceleration_value": "不适用",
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
    font-family: "Noto Sans", "Segoe UI", Roboto, "Helvetica Neue", Arial, sans-serif;
    display: flex;
    flex-direction: column;
    align-items: center;
    padding-top: 46px;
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
    font-size: 28px;
    font-weight: 400;
    color: #49454F;
  }}
  .tablet {{
    margin-top: 34px;
    width: 1180px;
    height: 760px;
    background: #FFFFFF;
    border-radius: 6px;
    box-shadow: 0 2px 10px rgba(33, 21, 61, 0.06);
    display: flex;
    flex-direction: column;
    overflow: hidden;
  }}
  .topbar {{
    height: 64px;
    padding: 0 28px;
    display: flex;
    align-items: center;
    justify-content: space-between;
  }}
  .app-name {{
    font-size: 24px;
    font-weight: 500;
    color: #1D1B20;
  }}
  .body-row {{
    flex: 1;
    display: flex;
    padding: 8px 20px 24px 12px;
  }}
  .rail {{
    width: 116px;
    display: flex;
    flex-direction: column;
    align-items: center;
    padding-top: 18px;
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
    padding-top: 28px;
  }}
  .content {{
    width: 690px;
    display: flex;
    flex-direction: column;
  }}
  .page-heading {{
    font-size: 36px;
    font-weight: 700;
    color: #1D1B20;
    margin-bottom: 12px;
  }}
  .status-row {{
    display: flex;
    align-items: center;
    gap: 8px;
    font-size: 19px;
    color: #49454F;
    margin-bottom: 22px;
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
    margin-bottom: 16px;
  }}
  .card {{
    background: #F3EDF7;
    border-radius: 22px;
    padding: 18px 22px;
    display: flex;
    align-items: center;
    justify-content: space-between;
  }}
  .card-left {{
    display: flex;
    flex-direction: column;
    gap: 4px;
  }}
  .card-title-row {{
    display: flex;
    align-items: center;
    gap: 8px;
    font-size: 16px;
    color: #49454F;
    font-weight: 500;
  }}
  .card-title-single {{
    font-size: 19px;
    color: #1D1B20;
    font-weight: 500;
  }}
  .card-value {{
    font-size: 22px;
    font-weight: 600;
    color: #1D1B20;
  }}
  .section-heading {{
    margin-top: 34px;
    margin-bottom: 12px;
    font-size: 21px;
    font-weight: 700;
    color: #1D1B20;
  }}
  .metrics {{
    margin-top: 12px;
    display: grid;
    grid-template-columns: 1fr 1fr;
    gap: 12px;
  }}
  .metric-card {{
    background: #F3EDF7;
    border-radius: 22px;
    padding: 18px 22px;
    display: flex;
    align-items: center;
    justify-content: space-between;
  }}
  svg {{ display: block; flex-shrink: 0; }}
</style>
</head>
<body>
  <div class="hero-title">{title}</div>
  <div class="hero-sub">{subtitle}</div>

  <div class="tablet">
    <div class="topbar">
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
            <svg width="22" height="22" viewBox="0 0 24 24" fill="none" stroke="#49454F" stroke-width="2"><path d="M14 2H6a2 2 0 0 0-2 2v16a2 2 0 0 0 2 2h12a2 2 0 0 0 2-2V8z"/><polyline points="14 2 14 8 20 8"/><line x1="8" y1="13" x2="16" y2="13"/><line x1="8" y1="17" x2="16" y2="17"/></svg>
          </div>
          <div class="rail-label">{tab_files}</div>
        </div>
        <div class="rail-item">
          <div class="rail-pill">
            <svg width="22" height="22" viewBox="0 0 24 24" fill="#49454F"><path d="M4 4h6v6H4V4zm10 0h6v6h-6V4zM4 14h6v6H4v-6zm10 3a3 3 0 1 1 6 0 3 3 0 0 1-6 0z"/></svg>
          </div>
          <div class="rail-label">{tab_plugins}</div>
        </div>
        <div class="rail-item">
          <div class="rail-pill">
            <svg width="22" height="22" viewBox="0 0 24 24" fill="#49454F"><path d="M19.14 12.94a7.43 7.43 0 0 0 .05-.94 7.43 7.43 0 0 0-.05-.94l2.03-1.58a.5.5 0 0 0 .12-.64l-1.92-3.32a.5.5 0 0 0-.61-.22l-2.39.96a7.1 7.1 0 0 0-1.63-.94l-.36-2.54a.48.48 0 0 0-.48-.41h-3.84a.48.48 0 0 0-.48.41l-.36 2.54c-.58.23-1.13.55-1.63.94l-2.39-.96a.5.5 0 0 0-.61.22L2.71 8.84a.5.5 0 0 0 .12.64l2.03 1.58a7.43 7.43 0 0 0-.05.94c0 .32.02.63.05.94l-2.03 1.58a.5.5 0 0 0-.12.64l1.92 3.32a.5.5 0 0 0 .61.22l2.39-.96c.5.39 1.05.71 1.63.94l.36 2.54c.05.24.25.41.48.41h3.84c.24 0 .44-.17.48-.41l.36-2.54c.58-.23 1.13-.55 1.63-.94l2.39.96c.22.09.47 0 .61-.22l1.92-3.32a.5.5 0 0 0-.12-.64l-2.03-1.58zM12 15.5a3.5 3.5 0 1 1 0-7 3.5 3.5 0 0 1 0 7z"/></svg>
          </div>
          <div class="rail-label">{tab_settings}</div>
        </div>
      </div>

      <div class="content-wrap">
        <div class="content">
          <div class="page-heading">{heading}</div>
          <div class="status-row">
            <svg width="20" height="20" viewBox="0 0 24 24" fill="#49454F"><path d="M12 2C6.48 2 2 6.48 2 12s4.48 10 10 10 10-4.48 10-10S17.52 2 12 2zm3 13H9V9h6v6z"/></svg>
            <span>{status_off}</span>
          </div>
          <div class="primary-btn">
            <svg width="22" height="22" viewBox="0 0 24 24" fill="#FFFFFF"><path d="M12 2C6.48 2 2 6.48 2 12s4.48 10 10 10 10-4.48 10-10S17.52 2 12 2zm-2 14.5v-9l6 4.5-6 4.5z"/></svg>
            <span>{start}</span>
          </div>
          <div class="card">
            <div class="card-title-row card-title-single">
              <svg width="20" height="20" viewBox="0 0 24 24" fill="#49454F"><path d="M3 17v2h6v-2H3zM3 5v2h10V5H3zm10 16v-2h8v-2h-8v-2h-2v6h2zM7 9v2H3v2h4v2h2V9H7zm14 4v-2H11v2h10zm-6-4h2V7h4V5h-4V3h-2v6z"/></svg>
              <span>{overlay}</span>
            </div>
            <svg width="22" height="22" viewBox="0 0 24 24" fill="#49454F"><path d="M9.29 6.71 13.88 11.3 14.59 12l-.71.7-4.59 4.59L10.71 18.71 17.41 12 10.71 5.29z"/></svg>
          </div>

          <div class="section-heading">{dashboard}</div>

          <div class="card">
            <div class="card-left">
              <div class="card-title-row">
                <svg width="18" height="18" viewBox="0 0 24 24" fill="#49454F"><path d="M4 4h6v6H4V4zm10 0h6v6h-6V4zM4 14h6v6H4v-6zm10 0h6v6h-6v-6z"/></svg>
                <span>{current_model}</span>
              </div>
              <div class="card-value">{model_value}</div>
            </div>
            <svg width="22" height="22" viewBox="0 0 24 24" fill="#49454F"><path d="M9.29 6.71 13.88 11.3 14.59 12l-.71.7-4.59 4.59L10.71 18.71 17.41 12 10.71 5.29z"/></svg>
          </div>

          <div class="metrics">
            <div class="metric-card">
              <div class="card-left">
                <div class="card-title-row">
                  <svg width="18" height="18" viewBox="0 0 24 24" fill="#49454F"><path d="M15 9H9v6h6V9zm-2 4h-2v-2h2v2zm8-2V9h-2V7c0-1.1-.9-2-2-2h-2V3h-2v2h-2V3H9v2H7c-1.1 0-2 .9-2 2v2H3v2h2v2H3v2h2v2c0 1.1.9 2 2 2h2v2h2v-2h2v2h2v-2h2c1.1 0 2-.9 2-2v-2h2v-2h-2v-2h2z"/></svg>
                  <span>{resources}</span>
                </div>
                <div class="card-value">{resources_value}</div>
              </div>
            </div>
            <div class="metric-card">
              <div class="card-left">
                <div class="card-title-row">
                  <svg width="18" height="18" viewBox="0 0 24 24" fill="#49454F"><path d="M7 2v11h3v9l7-12h-4l4-8z"/></svg>
                  <span>{acceleration}</span>
                </div>
                <div class="card-value">{acceleration_value}</div>
              </div>
              <svg width="22" height="22" viewBox="0 0 24 24" fill="#49454F"><path d="M9.29 6.71 13.88 11.3 14.59 12l-.71.7-4.59 4.59L10.71 18.71 17.41 12 10.71 5.29z"/></svg>
            </div>
          </div>
        </div>
      </div>
    </div>
  </div>
</body>
</html>
"""


def main() -> None:
    parser = argparse.ArgumentParser(description="Render LocalCap README hero PNG")
    parser.add_argument("--lang", choices=sorted(STRINGS), default="en")
    parser.add_argument("--out", required=True, help="Output PNG path")
    args = parser.parse_args()

    html = HTML_TEMPLATE.format(**STRINGS[args.lang])
    out_path = Path(args.out)
    out_path.parent.mkdir(parents=True, exist_ok=True)

    with sync_playwright() as p:
        browser = p.chromium.launch(headless=True)
        page = browser.new_page(viewport={"width": 1440, "height": 1020}, device_scale_factor=1)
        page.set_content(html, wait_until="load")
        page.screenshot(path=str(out_path))
        browser.close()


if __name__ == "__main__":
    main()
