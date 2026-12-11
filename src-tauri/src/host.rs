use crate::{
    app::{App, Attempt, Result, Snapshot},
    plex::SignInMethod,
};
use tauri::{Manager, State};

#[tauri::command]
async fn snapshot(app: State<'_, App>) -> Result<Snapshot> {
    app.snapshot().await
}

#[tauri::command]
async fn begin_sign_in(app: State<'_, App>, method: SignInMethod) -> Result<Attempt> {
    let mut attempt = app.begin_sign_in(method).await?;
    if let Some(url) = attempt.browser_url.take()
        && opener::open_browser(url).is_err()
    {
        app.cancel_sign_in(attempt.id).await?;
        return Err("Could not open the Plex authorization page.".into());
    }
    Ok(attempt)
}

#[tauri::command]
async fn poll_sign_in(app: State<'_, App>, id: String) -> Result<Option<Snapshot>> {
    app.poll_sign_in(id).await
}

#[tauri::command]
async fn cancel_sign_in(app: State<'_, App>, id: String) -> Result<()> {
    app.cancel_sign_in(id).await
}

#[tauri::command]
async fn refresh_session(app: State<'_, App>) -> Result<Snapshot> {
    app.refresh_session().await
}

#[tauri::command]
async fn resume_session(app: State<'_, App>) -> Result<Snapshot> {
    app.resume_session().await
}

#[tauri::command]
async fn switch_profile(app: State<'_, App>, id: String, pin: String) -> Result<Snapshot> {
    app.switch_profile(id, pin).await
}

#[tauri::command]
async fn select_server(app: State<'_, App>, id: String) -> Result<Snapshot> {
    app.select_server(id).await
}

#[tauri::command]
async fn sign_out_profile(app: State<'_, App>) -> Result<Snapshot> {
    app.sign_out_profile().await
}

#[tauri::command]
async fn sign_out(app: State<'_, App>) -> Result<Snapshot> {
    app.sign_out().await
}

pub(crate) fn run() {
    tauri::Builder::default()
        .setup(|app| {
            let folder = app.path().app_local_data_dir()?;
            app.manage(App::open(&folder)?);
            Ok(())
        })
        .invoke_handler(tauri::generate_handler![
            snapshot,
            begin_sign_in,
            poll_sign_in,
            cancel_sign_in,
            refresh_session,
            resume_session,
            switch_profile,
            select_server,
            sign_out_profile,
            sign_out
        ])
        .run(tauri::generate_context!())
        .expect("run Plexflix");
}
