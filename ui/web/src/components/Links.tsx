import { useApp } from "../context";
import { Badge, NavRow } from "../nukeui";

/** Rows for the project's own pages, which open outside. No component, since a group draws its lines between its own children. */
export function useLinks() {
  const { store, t } = useApp();
  return [
    <NavRow key="source" title={t("web_source")} icon={<Badge icon="github" />} onClick={() => void store.openLink("source")} />,
    <NavRow key="channel" title={t("web_channel")} icon={<Badge icon="channel" />} onClick={() => void store.openLink("channel")} />,
  ];
}
