import { useApp } from "../context";
import { Badge, Empty, Group, NavRow, type Open, Page, Pages, SwitchRow } from "../nukeui";
import { Appearance } from "./Appearance";

export const Settings = ({ back }: { back(): void }) => (
  <Pages home={(open) => <Main back={back} open={open} />}>{(_, close) => <Appearance back={close} />}</Pages>
);

function Main({ back, open }: { back(): void; open: Open }) {
  const { state, store, t } = useApp();
  const s = state.settings;
  return (
    <Page title={t("web_tab_settings")} back={back} backLabel={t("web_back")}>
      {!s ? <Empty title={t("web_load_failed")} /> : (
        <>
          <Group title={t("web_section_general")}>
            <NavRow title={t("web_appearance")} subtitle={t("web_appearance_desc")} icon={<Badge icon="palette" />} onClick={() => open("appearance")} />
          </Group>
          <Group title={t("web_section_developer")}>
            <SwitchRow
              title={t("web_developer_mode")} subtitle={t("web_developer_mode_desc")} icon={<Badge icon="dev" />}
              on={s.developerMode} onChange={(developerMode) => void store.setSettings({ developerMode })}
            />
          </Group>
        </>
      )}
    </Page>
  );
}
