import { useApp } from "../context";
import { Dialog } from "../nukeui";

/** Asks before WeChat restarts. `leaving`: it was not the user's idea, the page is just being closed. */
export function Restart({ leaving, onClose }: { leaving?: boolean; onClose(): void }) {
  const { store, t } = useApp();
  // It stays until WeChat is gone, or for the message that it is not.
  const restart = () => store.restart().then(() => false);
  return (
    <Dialog title={t("web_restart")} onClose={onClose} actions={[{ text: t(leaving ? "web_later" : "web_cancel") }, { text: t("web_restart"), tone: "accent", run: restart }]}>
      <p className="nk-say">{t(leaving ? "web_restart_leaving" : "web_restart_confirm")}</p>
    </Dialog>
  );
}
