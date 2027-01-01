//! What the start went through, for the case that nothing of the module can be seen in the host (docs/11 section 5).

use crate::sys;
use alloc::borrow::ToOwned;
use alloc::format;
use alloc::string::String;

#[derive(Default)]
pub struct Record(String);

impl Record {
    pub fn step(&mut self, text: &str) {
        self.0.extend(text.chars().take(500).map(|c| if c.is_control() { ' ' } else { c }));
        self.0.push('\n');
    }

    /// A record that cannot be written must not disturb the host.
    pub fn write(&self, data_dir: &str, process: &str) {
        let _ = sys::write(&format!("{data_dir}/cache/{}", file_name(process)), self.0.as_bytes(), 0o600);
    }
}

fn file_name(process: &str) -> String {
    match process.split_once(':') {
        Some((_, suffix)) => format!("nuke-zygisk-{suffix}.txt"),
        None => "nuke-zygisk.txt".to_owned(),
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn each_step_is_a_line() {
        let mut record = Record::default();
        record.step("pre_ok");
        record.step("bootstrap_failed:a\nb\r");
        assert_eq!(record.0, "pre_ok\nbootstrap_failed:a b \n");
    }

    #[test]
    fn each_process_has_its_file() {
        assert_eq!(file_name("com.tencent.mm"), "nuke-zygisk.txt");
        assert_eq!(file_name("com.tencent.mm:push"), "nuke-zygisk-push.txt");
    }

    #[test]
    fn a_missing_folder_is_no_problem() {
        Record::default().write("/nonexistent", "a");
    }
}
