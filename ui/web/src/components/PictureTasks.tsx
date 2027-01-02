import { useEffect, useState } from "react";
import { type FeatureOption, kindOf, type PeerEntry, type PeerPicture } from "../bridge/protocol";
import { useApp } from "../context";
import { Avatar, Dialog, Group, NavRow } from "../nukeui";
import { describe } from "../state";
import { useTexts } from "./Options";
import { kindsOf, PeerChooser, usePictures } from "./PeerEditor";
import { toSquare } from "./pictures";

type PicturesOption = Extract<FeatureOption, { kind: "peer_pictures" }>;

/** The tasks with `task` in the place `at`, which may be the one behind the last; null takes the one there away. */
export const withTask = (tasks: PeerPicture[], at: number, task: PeerPicture | null): PeerPicture[] =>
  [...tasks.slice(0, at), ...(task ? [task] : []), ...tasks.slice(at + 1)];

/**
 * Rows of the options dialog itself: each conversation with its picture, and one for the next. They are part of its draft.
 * `onOpen` tells whether a dialog stands in for it.
 */
export function PictureTasks({ featureId, option, onChange, onOpen }: {
  featureId: string; option: PicturesOption; onChange(tasks: PeerPicture[]): void; onOpen(isOpen: boolean): void;
}) {
  const { store, t } = useApp();
  const { title, subtitle } = useTexts(featureId, option);
  const [peers, setPeers] = useState<PeerEntry[] | null>(null);
  const [editing, setEditing] = useState<number | null>(null);
  const tasks = option.value;
  // Until then, and when it fails, the ids stand for the names.
  useEffect(() => void store.loadPeers().then(setPeers, () => {}), [store]);
  const edit = (at: number | null) => {
    setEditing(at);
    onOpen(at !== null);
  };
  const nameOf = (id: string) => peers?.find((p) => p.id === id)?.name ?? id;
  return (
    <>
      {tasks.map(({ peer, picture }, at) => {
        const isUnknown = peers !== null && !peers.some((p) => p.id === peer);
        return <NavRow key={peer} title={nameOf(peer)} subtitle={isUnknown && t("web_peers_unknown")} icon={<Avatar name={nameOf(peer)} src={picture} />} onClick={() => edit(at)} />;
      })}
      {tasks.length < option.maxItems && <NavRow title={title} subtitle={subtitle} icon={<Avatar name="" />} onClick={() => edit(tasks.length)} />}
      {editing !== null && (
        <TaskEditor
          title={tasks[editing] ? t("web_tasks_edit") : title} task={tasks[editing] ?? null} option={option} nameOf={nameOf}
          onChange={(task) => onChange(withTask(tasks, editing, task))} onClose={() => edit(null)}
        />
      )}
    </>
  );
}

/** Whom, and which picture. Null makes a new task, or takes this one away. */
function TaskEditor({ title, task, option, nameOf, onChange, onClose }: {
  title: string; task: PeerPicture | null; option: PicturesOption; nameOf(id: string): string; onChange(task: PeerPicture | null): void; onClose(): void;
}) {
  const { store, t } = useApp();
  const [{ peer, picture }, setDraft] = useState<PeerPicture>(task ?? { peer: "", picture: "" });
  const [isChoosing, setChoosing] = useState(false);
  const [picking, setPicking] = useState<{ busy: boolean; error: string | null }>({ busy: false, error: null });
  const avatar = usePictures();
  const pick = () => {
    setPicking({ busy: true, error: null });
    store.pickPicture(512).then(async (chosen) => {
      const square = chosen && (await toSquare(chosen, 256, "image/webp"));
      if (square) setDraft((all) => ({ ...all, picture: square }));
      setPicking({ busy: false, error: null });
    }).catch((e: unknown) => setPicking({ busy: false, error: describe(e) }));
  };
  const isSame = task !== null && task.peer === peer && task.picture === picture;
  return (
    <Dialog
      title={title} onClose={onClose} behind={isChoosing}
      actions={[
        { text: t("web_cancel") },
        ...(task ? [{ text: t("web_groups_delete"), tone: "danger" as const, run: () => onChange(null) }] : []),
        { text: t("web_confirm"), tone: "accent", disabled: !peer || !picture || isSame, run: () => onChange({ peer, picture }) },
      ]}
    >
      <Group>
        <NavRow
          title={peer ? nameOf(peer) : t("web_tasks_peer")} subtitle={t(peer ? "web_tasks_change" : "web_tasks_peer_none")}
          icon={peer ? avatar({ id: peer, name: nameOf(peer), kind: kindOf(peer), known: true }) : <Avatar name="" />} onClick={() => setChoosing(true)}
        />
        <NavRow
          title={t("web_tasks_picture")} subtitle={picking.error ?? t(picture ? "web_tasks_change" : "web_tasks_picture_none")}
          icon={<Avatar name="" src={picture} />} disabled={picking.busy} onClick={pick}
        />
      </Group>
      {isChoosing && (
        <PeerChooser
          title={t("web_tasks_peer")} kinds={kindsOf(option)} chosen={peer ? [peer] : []} taken={option.value.map((o) => o.peer).filter((id) => id !== task?.peer)}
          onChoose={(p) => setDraft((all) => ({ ...all, peer: p.id }))} onClose={() => setChoosing(false)}
        />
      )}
    </Dialog>
  );
}
