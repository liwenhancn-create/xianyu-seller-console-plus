import { createApp, h, nextTick, type App } from "vue";
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";

const systemApi = vi.hoisted(() => ({
  getOnboardingStatus: vi.fn(),
  exportDiagnostics: vi.fn(),
}));

vi.mock("@/api/system", () => systemApi);

import SetupChecklist from "@/views/dashboard/components/SetupChecklist.vue";
import AboutPanel from "@/views/settings/components/AboutPanel.vue";

let app: App<Element> | null = null;
let host: HTMLDivElement | null = null;

async function flushUi() {
  await Promise.resolve();
  await Promise.resolve();
  await nextTick();
  await Promise.resolve();
  await nextTick();
}

function mountSetupChecklist() {
  host = document.createElement("div");
  document.body.appendChild(host);
  app = createApp({ render: () => h(SetupChecklist) });
  app.component("RouterLink", {
    setup(_, { slots }) {
      return () => h("a", slots.default?.());
    },
  });
  app.mount(host);
  return host;
}

function mountAboutPanel() {
  host = document.createElement("div");
  document.body.appendChild(host);
  app = createApp(AboutPanel);
  app.mount(host);
  return host;
}

const originalCreateObjectURL = URL.createObjectURL;
const originalRevokeObjectURL = URL.revokeObjectURL;
const originalAnchorClick = HTMLAnchorElement.prototype.click;

beforeEach(() => {
  vi.clearAllMocks();
  window.localStorage.clear();
  URL.createObjectURL = vi.fn(() => "blob:mock-diagnostics");
  URL.revokeObjectURL = vi.fn();
  HTMLAnchorElement.prototype.click = vi.fn();
});

afterEach(() => {
  app?.unmount();
  app = null;
  host?.remove();
  host = null;
  URL.createObjectURL = originalCreateObjectURL;
  URL.revokeObjectURL = originalRevokeObjectURL;
  HTMLAnchorElement.prototype.click = originalAnchorClick;
});

describe("首次上手清单", () => {
  it("按真实状态展示未完成步骤与进度", async () => {
    systemApi.getOnboardingStatus.mockResolvedValue({
      code: 200,
      data: {
        accountCount: 1,
        onlineCount: 1,
        autoDeliveryConfigCount: 0,
        accountBound: true,
        autoDeliveryConfigured: false,
        completed: false,
      },
      msg: "ok",
    });

    const root = mountSetupChecklist();
    await flushUi();

    expect(root.textContent).toContain("首次上手");
    expect(root.textContent).toContain("2/3");
    expect(root.textContent).toContain("配置第一条自动发货");
    expect(root.textContent).toContain("去配置");
  });

  it("点击不再显示后收起并写入 localStorage", async () => {
    systemApi.getOnboardingStatus.mockResolvedValue({
      code: 200,
      data: {
        accountCount: 0,
        onlineCount: 0,
        autoDeliveryConfigCount: 0,
        accountBound: false,
        autoDeliveryConfigured: false,
        completed: false,
      },
      msg: "ok",
    });

    const root = mountSetupChecklist();
    await flushUi();
    expect(root.querySelector(".setup")).toBeTruthy();

    const dismissButton = Array.from(root.querySelectorAll("button")).find(
      (btn) => btn.textContent?.trim() === "不再显示"
    );
    expect(dismissButton).toBeTruthy();
    dismissButton!.click();
    await flushUi();

    expect(root.querySelector(".setup")).toBeFalsy();
    expect(window.localStorage.getItem("xianyu_setup_checklist_dismissed_v1")).toBe("1");
  });

  it("接口失败时不渲染清单，不影响其他内容", async () => {
    systemApi.getOnboardingStatus.mockRejectedValue(new Error("network"));

    const root = mountSetupChecklist();
    await flushUi();

    expect(root.querySelector(".setup")).toBeFalsy();
  });
});

describe("设置页关于：一键诊断包", () => {
  it("点击下载诊断包调用导出接口并触发浏览器下载", async () => {
    systemApi.exportDiagnostics.mockResolvedValue(new Blob(["zip"], { type: "application/zip" }));

    const root = mountAboutPanel();
    await flushUi();

    const downloadButton = Array.from(root.querySelectorAll("button")).find((btn) =>
      btn.textContent?.includes("下载诊断包")
    );
    expect(downloadButton).toBeTruthy();
    downloadButton!.click();
    await flushUi();

    expect(systemApi.exportDiagnostics).toHaveBeenCalledTimes(1);
    expect(URL.createObjectURL).toHaveBeenCalledTimes(1);
    expect(HTMLAnchorElement.prototype.click).toHaveBeenCalledTimes(1);
  });

  it("导出失败时展示错误提示", async () => {
    systemApi.exportDiagnostics.mockRejectedValue(new Error("导出诊断包失败，请确认本机服务正在运行"));

    const root = mountAboutPanel();
    await flushUi();

    const downloadButton = Array.from(root.querySelectorAll("button")).find((btn) =>
      btn.textContent?.includes("下载诊断包")
    );
    downloadButton!.click();
    await flushUi();

    expect(root.textContent).toContain("导出诊断包失败，请确认本机服务正在运行");
  });
});
