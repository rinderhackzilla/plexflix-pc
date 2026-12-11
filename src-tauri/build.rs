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
            "revalidate",
            "home",
            "library_items",
            "library_collections",
            "library_filters",
            "collection_items",
            "details",
            "search",
            "set_watched",
            "remove_from_continue_watching",
        ]),
    ))
    .expect("configure Tauri");
}
