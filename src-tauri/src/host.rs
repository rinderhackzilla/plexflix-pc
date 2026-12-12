use crate::{
    app::{
        App, Attempt, Credits, Details, Discover, Filters, Home, Outcome, Result, SeerrSnapshot,
        Snapshot, TitlePage, Trending, failure,
    },
    catalog::{Browse, Hub, Page},
    plex::SignInMethod,
    seerr,
};
use tauri::{
    Manager, State,
    http::{Response, StatusCode, header},
};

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
        return Err(failure("browserUnavailable"));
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

#[tauri::command]
async fn revalidate(app: State<'_, App>) -> Result<Snapshot> {
    app.revalidate().await
}

#[tauri::command]
async fn home(app: State<'_, App>) -> Result<Home> {
    app.home().await
}

#[tauri::command]
async fn library_items(
    app: State<'_, App>,
    section: String,
    browse: Browse,
    start: u64,
    size: u64,
) -> Result<Page> {
    app.library_items(section, browse, start, size).await
}

#[tauri::command]
async fn library_collections(
    app: State<'_, App>,
    section: String,
    start: u64,
    size: u64,
) -> Result<Page> {
    app.library_collections(section, start, size).await
}

#[tauri::command]
async fn library_filters(app: State<'_, App>, section: String, browse: Browse) -> Result<Filters> {
    app.library_filters(section, browse).await
}

#[tauri::command]
async fn collection_items(app: State<'_, App>, key: String, start: u64, size: u64) -> Result<Page> {
    app.collection_items(key, start, size).await
}

#[tauri::command]
async fn details(app: State<'_, App>, key: String) -> Result<Details> {
    app.details(key).await
}

#[tauri::command]
async fn search(app: State<'_, App>, query: String) -> Result<Vec<Hub>> {
    app.search(query).await
}

#[tauri::command]
async fn set_watched(app: State<'_, App>, key: String, watched: bool) -> Result<()> {
    app.set_watched(key, watched).await
}

#[tauri::command]
async fn remove_from_continue_watching(app: State<'_, App>, key: String) -> Result<()> {
    app.remove_from_continue_watching(key).await
}

#[tauri::command]
async fn library_hubs(app: State<'_, App>, section: String) -> Result<Vec<Hub>> {
    app.library_hubs(section).await
}

#[tauri::command]
async fn person(app: State<'_, App>, id: String) -> Result<Vec<Credits>> {
    app.person(id).await
}

/// Checks a Seerr/Jellyseerr address for the settings page. Nothing is
/// stored, resolved or contacted (ADR-006).
#[tauri::command]
fn seerr_endpoint(url: String) -> seerr::Assessment {
    seerr::assess(&url)
}

/// The Requests state; reads a saved connection and resumes its session.
#[tauri::command]
async fn seerr_status(app: State<'_, App>) -> Result<SeerrSnapshot> {
    Ok(app.seerr_status().await)
}

/// Tests the address, then signs in to Requests with the active Plex profile.
/// `confirm` is the owner's confirmation of an unencrypted private endpoint.
#[tauri::command]
async fn seerr_connect(app: State<'_, App>, url: String, confirm: bool) -> Result<SeerrSnapshot> {
    app.seerr_connect(url, confirm).await
}

#[tauri::command]
async fn seerr_disconnect(app: State<'_, App>) -> Result<SeerrSnapshot> {
    app.seerr_disconnect().await
}

#[tauri::command]
async fn seerr_discover(app: State<'_, App>, language: String) -> Result<Discover> {
    app.seerr_discover(language).await
}

#[tauri::command]
async fn seerr_title(
    app: State<'_, App>,
    media_type: String,
    id: u64,
    language: String,
) -> Result<TitlePage> {
    app.seerr_title(media_type, id, language).await
}

#[tauri::command]
async fn seerr_request(
    app: State<'_, App>,
    media_type: String,
    id: u64,
    seasons: Vec<u32>,
) -> Result<Outcome> {
    app.seerr_request(media_type, id, seasons).await
}

#[tauri::command]
async fn seerr_search(
    app: State<'_, App>,
    query: String,
    language: String,
) -> Result<Vec<crate::seerr::Title>> {
    app.seerr_search(query, language).await
}

#[tauri::command]
async fn trending(app: State<'_, App>, language: String) -> Result<Trending> {
    app.trending(language).await
}

/// Serves artwork to the WebView as `http://art.localhost/{width}x{height}{source}`.
/// The PMS credential never reaches the WebView.
fn artwork_response(
    result: Option<Result<std::sync::Arc<crate::catalog::Artwork>>>,
) -> Response<Vec<u8>> {
    let builder = Response::builder().header(header::CACHE_CONTROL, "no-store");
    let response = match result {
        // The WebView reads artwork pixels for the artwork-driven colors.
        Some(Ok(artwork)) => builder
            .status(StatusCode::OK)
            .header(header::ACCESS_CONTROL_ALLOW_ORIGIN, "*")
            .header(header::CONTENT_TYPE, artwork.content_type.as_str())
            .body(artwork.bytes.clone()),
        Some(Err(error)) if error.code == "invalidRequest" => {
            builder.status(StatusCode::BAD_REQUEST).body(Vec::new())
        }
        Some(Err(_)) => builder.status(StatusCode::NOT_FOUND).body(Vec::new()),
        None => builder
            .status(StatusCode::METHOD_NOT_ALLOWED)
            .body(Vec::new()),
    };
    response.unwrap_or_else(|_| Response::new(Vec::new()))
}

pub(crate) fn run() {
    tauri::Builder::default()
        .setup(|app| {
            let folder = app.path().app_local_data_dir()?;
            app.manage(App::open(&folder)?);
            Ok(())
        })
        .register_asynchronous_uri_scheme_protocol("art", |context, request, responder| {
            let handle = context.app_handle().clone();
            let get = request.method() == tauri::http::Method::GET;
            let path = request.uri().path().to_owned();
            tauri::async_runtime::spawn(async move {
                let result = if get {
                    Some(handle.state::<App>().artwork(&path).await)
                } else {
                    None
                };
                responder.respond(artwork_response(result));
            });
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
            sign_out,
            revalidate,
            home,
            library_items,
            library_collections,
            library_filters,
            collection_items,
            details,
            search,
            set_watched,
            remove_from_continue_watching,
            library_hubs,
            person,
            seerr_endpoint,
            seerr_status,
            seerr_connect,
            seerr_disconnect,
            seerr_discover,
            seerr_title,
            seerr_request,
            seerr_search,
            trending
        ])
        .run(tauri::generate_context!())
        .expect("run Plexflix");
}
