fn main() {
    tauri_build::try_build(tauri_build::Attributes::new().app_manifest(
        tauri_build::AppManifest::new().commands(&[
            "snapshot",
            "begin_sign_in",
            "poll_sign_in",
            "cancel_sign_in",
            "switch_profile",
            "select_server",
            "refresh_session",
            "resume_session",
            "sign_out",
            "sign_out_profile",
        ]),
    ))
    .expect("configure Tauri");
}
