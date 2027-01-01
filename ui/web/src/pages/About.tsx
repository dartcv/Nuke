import { useState } from "react";
import { useLinks } from "../components/Links";
import { TextDialog } from "../components/TextDialog";
import { useApp } from "../context";
import { Badge, Code, Group, Icon, NavRow, type Open, Page, Pages, Row } from "../nukeui";
import { LOADERS } from "./Home";
import { Licenses } from "./Licenses";

/** The licenses open over it, as it opened over the home page. */
export const About = ({ back }: { back(): void }) => (
  <Pages home={(open) => <Facts back={back} open={open} />}>{(_, close) => <Licenses back={close} />}</Pages>
);

function Facts({ back, open }: { back(): void; open: Open }) {
  const { state, t } = useApp();
  const [record, setRecord] = useState(false);
  const { info } = state;
  const links = useLinks();
  const facts: [string, string | undefined | null][] = [
    [t("web_info_version"), info.version],
    [t("web_info_build"), info.buildId],
    [t("web_info_host"), info.hostVersion],
    [t("web_info_loader"), info.loader && (LOADERS[info.loader] ?? info.loader)],
    [t("web_info_framework"), info.framework && (info.frameworkApi ? `${info.framework} (API ${info.frameworkApi})` : info.framework)],
    [t("web_info_identity"), state.queries?.identity?.slice(0, 12)],
  ];
  return (
    <Page title={t("web_about")} back={back} backLabel={t("web_back")}>
      <div className="logo"><Icon name="module" size={46} /></div>
      <Group title={t("app_name")} lines={14}>
        {facts.map(([name, value]) => value && <Row key={name} title={name} more={<Code>{value}</Code>} />)}
      </Group>
      <Group lines={64}>
        {info.zygiskRecord && (
          <NavRow title={t("web_zygisk_record")} icon={<Badge icon="report" />} onClick={() => setRecord(true)} />
        )}
        <NavRow title={t("web_licenses")} icon={<Badge icon="license" />} onClick={() => open("licenses")} />
        {links}
      </Group>
      {record && <TextDialog title={t("web_zygisk_record")} text={info.zygiskRecord ?? ""} onClose={() => setRecord(false)} />}
    </Page>
  );
}
