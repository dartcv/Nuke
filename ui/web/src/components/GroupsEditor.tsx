import { useState } from "react";
import type { FeatureOption, PeerGroup } from "../bridge/protocol";
import { useApp } from "../context";
import type { StringKey } from "../i18n/keys.gen";
import { Avatar, Dialog, Group, NavRow, Row, TextField } from "../nukeui";
import { describe } from "../state";
import { type EditorProps, useTexts } from "./Options";
import { kindsOf, PeerPicker } from "./PeerEditor";

type GroupsOption = Extract<FeatureOption, { kind: "peer_groups" }>;

const MAX_NAME = 30;

/** Why a group cannot be kept, or null. */
export function groupProblem(group: PeerGroup, others: PeerGroup[], maxPeers: number): StringKey | null {
  const name = group.name.trim();
  if (name === "" || name.length > MAX_NAME) return "web_groups_name_missing";
  if (others.some((o) => o.name === name)) return "web_groups_name_taken";
  return group.peers.length === 0 || group.peers.length > maxPeers ? "web_groups_friends_missing" : null;
}

/** Makes groups of friends and, where the option takes them, of group chats. */
export function GroupsEditor({ featureId, option, onChange, onClose }: EditorProps<GroupsOption>) {
  const { t } = useApp();
  const { title, subtitle } = useTexts(featureId, option);
  const [groups, setGroups] = useState(option.value);
  const [editing, setEditing] = useState<number | null>(null);
  const put = (group: PeerGroup | null) => setGroups((all) => {
    const next = [...all];
    next.splice(editing!, 1, ...(group ? [group] : []));
    return next;
  });
  return (
    <Dialog
      title={title} onClose={onClose} behind={editing !== null}
      actions={[
        { text: t("web_cancel") },
        { text: t("web_confirm"), tone: "accent", disabled: JSON.stringify(groups) === JSON.stringify(option.value), run: () => onChange(groups) },
      ]}
    >
      {subtitle && <p className="nk-hint">{subtitle}</p>}
      <Group>
        {groups.map((g, i) => <NavRow key={g.name} title={g.name} subtitle={t("web_groups_size", g.peers.length)} icon={<Avatar name={g.name} src={g.picture} />} onClick={() => setEditing(i)} />)}
        {groups.length < option.maxItems && <NavRow title={t("web_groups_new")} onClick={() => setEditing(groups.length)} />}
      </Group>
      {editing !== null && (
        <GroupEditor
          group={groups[editing] ?? null} others={groups.filter((_, i) => i !== editing)} maxPeers={option.maxPeers} withGroups={option.groups} onChange={put} onClose={() => setEditing(null)}
        />
      )}
    </Dialog>
  );
}

/** One group; null makes a new one, or takes this one away. */
function GroupEditor({ group, others, maxPeers, withGroups, onChange, onClose }: {
  group: PeerGroup | null; others: PeerGroup[]; maxPeers: number; withGroups: boolean; onChange(group: PeerGroup | null): void; onClose(): void;
}) {
  const { store, t } = useApp();
  const [draft, setDraft] = useState<PeerGroup>(group ?? { name: "", peers: [], picture: "" });
  const [state, setState] = useState<{ picking: boolean; error: string | null }>({ picking: false, error: null });
  const change = (part: Partial<PeerGroup>) => setDraft((all) => ({ ...all, ...part }));
  const pick = () => {
    setState({ picking: true, error: null });
    store.pickPicture(512).then(async (picture) => {
      if (picture) change({ picture: await toSquare(picture) });
      setState({ picking: false, error: null });
    }).catch((e: unknown) => setState({ picking: false, error: describe(e) }));
  };
  const problem = groupProblem(draft, others, maxPeers);
  return (
    <Dialog
      title={t(group ? "web_groups_edit" : "web_groups_new")} onClose={onClose}
      actions={[
        { text: t("web_cancel") },
        ...(group ? [{ text: t("web_groups_delete"), tone: "danger" as const, run: () => onChange(null) }] : []),
        { text: t("web_confirm"), tone: "accent", disabled: problem !== null, run: () => onChange({ ...draft, name: draft.name.trim() }) },
      ]}
    >
      <TextField label={t("web_groups_name")} placeholder={t("web_groups_name")} value={draft.name} maxLength={MAX_NAME} onChange={(name) => change({ name })} />
      {problem && <p className="nk-hint">{t(problem, maxPeers)}</p>}
      <Group>
        <NavRow
          title={t("web_groups_picture")} subtitle={state.error ?? t(draft.picture ? "web_groups_picture_own" : "web_groups_picture_first")}
          icon={<Avatar name={draft.name} src={draft.picture} />} disabled={state.picking} onClick={pick}
        />
        {draft.picture && <Row title={t("web_groups_picture_reset")} onClick={() => change({ picture: "" })} />}
      </Group>
      <PeerPicker chosen={draft.peers} kinds={kindsOf({ groups: withGroups })} limit={maxPeers} onChange={(peers) => change({ peers })} />
    </Dialog>
  );
}

/** The middle of a picture, small enough to be kept among the settings. */
async function toSquare(url: string): Promise<string> {
  const picture = new Image();
  picture.src = url;
  await picture.decode();
  const side = Math.min(picture.width, picture.height);
  const canvas = document.createElement("canvas");
  canvas.width = canvas.height = 128;
  const pen = canvas.getContext("2d")!;
  // JPEG knows no transparency.
  pen.fillStyle = "#fff";
  pen.fillRect(0, 0, 128, 128);
  pen.drawImage(picture, (picture.width - side) / 2, (picture.height - side) / 2, side, side, 0, 0, 128, 128);
  return canvas.toDataURL("image/jpeg", 0.85);
}
