import { createContext, useContext } from "react";
import type { Translate } from "./i18n/i18n";
import type { AppState, Store } from "./state";

export interface App { state: AppState; store: Store; t: Translate }

export const AppContext = createContext<App | null>(null);

export function useApp(): App {
  const app = useContext(AppContext);
  if (!app) throw new Error("useApp outside AppContext");
  return app;
}
