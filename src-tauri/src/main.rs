#![cfg_attr(not(debug_assertions), windows_subsystem = "windows")]

#[cfg(not(all(target_os = "windows", target_arch = "x86_64")))]
compile_error!("Plexflix targets Windows 11 x64");

mod app;
mod catalog;
mod host;
mod matching;
mod plex;
mod seerr;
mod storage;

fn main() {
    host::run();
}
