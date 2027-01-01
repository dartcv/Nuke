import { useCallback, useEffect, useState } from "react";
import type { DeviceLevel, DeviceReport, FlagKind } from "../bridge/protocol";
import { useApp } from "../context";
import type { StringKey } from "../i18n/keys.gen";
import { Group, type IconName, Mark, Page, Pill, Row, StatusCard, type Tone } from "../nukeui";

const VERDICTS: Record<DeviceReport["verdict"], { title: StringKey; icon: IconName; tone: Tone }> = {
  TRUSTED: { title: "web_device_trusted", icon: "shield", tone: "success" },
  CAUTION: { title: "web_device_caution", icon: "shield", tone: "warning" },
  ALERT: { title: "web_device_alert", icon: "bug", tone: "danger" },
  UNKNOWN: { title: "web_device_unknown", icon: "info", tone: "text-2" },
};
const LEVELS: Record<DeviceLevel, { title: StringKey; tone: Tone }> = {
  ALERT: { title: "web_device_level_alert", tone: "danger" },
  WARN: { title: "web_device_level_warn", tone: "warning" },
  INFO: { title: "web_device_level_info", tone: "accent" },
  UNKNOWN: { title: "web_device_level_unknown", tone: "text-2" },
  OK: { title: "web_device_level_ok", tone: "success" },
};
const KINDS: Record<FlagKind, StringKey> = { HARD: "web_device_kind_hard", WEAK: "web_device_kind_weak", ENV: "web_device_kind_env", NOTE: "web_device_kind_note" };

/** Checks when it is opened. */
export function Device({ back }: { back(): void }) {
  const { store, t } = useApp();
  const [result, setResult] = useState<DeviceReport | string | null>(null);
  const run = useCallback(() => {
    setResult(null);
    void store.checkDevice().then(setResult);
  }, [store]);
  useEffect(run, [run]);
  const report = typeof result === "object" ? result : null;
  const head = report ? VERDICTS[report.verdict] : { title: "web_device_failed" as const, icon: "info" as const, tone: "danger" as const };
  return (
    <Page title={t("web_device")} back={back} backLabel={t("web_back")}>
      {result === null ? <StatusCard title={t("web_device_running")} icon="shield" tone="accent" disabled onClick={run} />
        : <StatusCard title={t(head.title)} subtitle={typeof result === "string" ? result : t("web_device_again")} icon={head.icon} tone={head.tone} onClick={run} />}
      <p className="nk-hint under">{t("web_device_hint")}</p>
      {report && <Found report={report} />}
    </Page>
  );
}

function Found({ report: { checks, flags } }: { report: DeviceReport }) {
  const { t } = useApp();
  const tripped = flags.filter((f) => f.tripped).length;
  const kinds = [...new Set(flags.map((f) => f.kind))];
  return (
    <>
      <Group title={t("web_device_checks")} lines={64}>
        {checks.map((c) => {
          const { title, tone } = LEVELS[c.level];
          return (
            <Row
              key={c.id} title={t.find(`web_device_check_${c.id}`) ?? c.id} subtitle={c.detail} icon={<Mark tone={tone} />}
              tail={<Pill tone={tone}>{t(title)}</Pill>}
            />
          );
        })}
      </Group>
      <Group title={t("web_device_tripwire")} lines={16}>
        <Row
          title={tripped ? t("web_device_tripwire_tripped", tripped) : t("web_device_tripwire_clear")}
          subtitle={flags.length ? t("web_device_flags_hint") : t("web_device_flags_none")}
        />
        {kinds.map((kind) => (
          <Row
            key={kind} title={t(KINDS[kind])}
            more={<span className="flags">{flags.filter((f) => f.kind === kind).map((f) => <Pill key={f.name} tone={f.tripped ? "danger" : "text-2"}>{f.name}</Pill>)}</span>}
          />
        ))}
      </Group>
    </>
  );
}
