import { mount } from "./App";
import { createBridge } from "./bridge/client";

declare global {
  interface Window {
    NukeBridge?: { postMessage(json: string): void };
    __nukeBridge?: { receive(message: unknown): void };
  }
}

const bridge = createBridge((json) => {
  if (!window.NukeBridge) throw new Error("The page is not running inside the module");
  window.NukeBridge.postMessage(json);
});
window.__nukeBridge = bridge;
mount(bridge);
