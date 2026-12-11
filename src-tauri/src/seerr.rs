//! Seerr/Jellyseerr endpoint policy (ADR-006).
//!
//! The settings page checks an endpoint with [`assess`] before anything is
//! stored or sent. The pinned LAN transport below is exercised by tests until
//! the Stage 4 adapter uses it; no Seerr request is made yet.

use std::net::IpAddr;
#[cfg(test)]
use std::{future::Future, io, net::SocketAddr};

#[cfg(test)]
use reqwest::StatusCode;
use reqwest::Url;
use serde::Serialize;
#[cfg(test)]
use tokio::net::TcpStream;

/// How an entered Seerr address may be used.
#[derive(Debug, PartialEq, Serialize)]
#[serde(rename_all = "camelCase", tag = "kind")]
pub(crate) enum Assessment {
    /// HTTPS with certificate validation.
    Secure { endpoint: String },
    /// HTTP on a private network: only after a warning and confirmation of
    /// this exact endpoint, because the Plex credential is sent to it. A host
    /// name must resolve exclusively to private addresses when connecting.
    PrivateHttp { endpoint: String, resolves: bool },
    /// Not usable; `reason` selects the explanation.
    Rejected { reason: &'static str },
}

/// Checks an endpoint the owner entered. Nothing is resolved or contacted.
pub(crate) fn assess(input: &str) -> Assessment {
    let text = input.trim();
    let with_scheme = if text.contains("://") {
        text.to_owned()
    } else {
        format!("https://{text}")
    };
    let Ok(url) = Url::parse(&with_scheme) else {
        return Assessment::Rejected { reason: "invalid" };
    };
    if !url.username().is_empty()
        || url.password().is_some()
        || url.query().is_some()
        || url.fragment().is_some()
        || url.host_str().is_none_or(str::is_empty)
    {
        return Assessment::Rejected { reason: "invalid" };
    }
    let endpoint = url.as_str().to_owned();
    match url.scheme() {
        "https" => Assessment::Secure { endpoint },
        "http" => {
            let host = url.host_str().unwrap_or_default();
            match host
                .trim_start_matches('[')
                .trim_end_matches(']')
                .parse::<IpAddr>()
            {
                Ok(ip) if private_address(ip) => Assessment::PrivateHttp {
                    endpoint,
                    resolves: false,
                },
                Ok(_) => Assessment::Rejected {
                    reason: "publicHttp",
                },
                Err(_) => Assessment::PrivateHttp {
                    endpoint,
                    resolves: true,
                },
            }
        }
        _ => Assessment::Rejected { reason: "scheme" },
    }
}

fn private_address(ip: IpAddr) -> bool {
    match ip.to_canonical() {
        IpAddr::V4(ip) => ip.is_private() || ip.is_loopback(),
        IpAddr::V6(ip) => ip.is_unique_local() || ip.is_loopback(),
    }
}

#[cfg(test)]
fn pin_addresses(addresses: &[SocketAddr]) -> io::Result<SocketAddr> {
    if addresses.is_empty()
        || addresses
            .iter()
            .any(|address| !private_address(address.ip()))
    {
        return Err(io::Error::other(
            "Seerr HTTP requires exclusively private DNS destinations",
        ));
    }
    Ok(addresses[0])
}

#[cfg(test)]
async fn connect_pinned(addresses: &[SocketAddr]) -> io::Result<TcpStream> {
    let pinned = pin_addresses(addresses)?;
    let stream = TcpStream::connect(pinned).await?;
    if stream.peer_addr()? != pinned {
        return Err(io::Error::other(
            "Seerr destination does not match the pinned address",
        ));
    }
    Ok(stream)
}

#[cfg(test)]
async fn connect_confirmed_http(
    endpoint: &Url,
    confirmed: Option<&Url>,
    resolve: impl Future<Output = io::Result<Vec<SocketAddr>>>,
) -> io::Result<TcpStream> {
    validate_endpoint(endpoint, confirmed)?;
    if endpoint.scheme() != "http" {
        return Err(io::Error::other("Use the TLS transport for HTTPS"));
    }
    let addresses = resolve.await?;
    let expected_port = endpoint
        .port_or_known_default()
        .ok_or_else(|| io::Error::other("Missing port"))?;
    if addresses
        .iter()
        .any(|address| address.port() != expected_port)
    {
        return Err(io::Error::other("Seerr HTTP destination port changed"));
    }
    connect_pinned(&addresses).await
}

#[cfg(test)]
fn validate_endpoint(url: &Url, confirmed_endpoint: Option<&Url>) -> io::Result<()> {
    if !url.username().is_empty()
        || url.password().is_some()
        || url.query().is_some()
        || url.fragment().is_some()
    {
        return Err(io::Error::other("Invalid Seerr endpoint"));
    }
    match url.scheme() {
        "https" => Ok(()),
        "http" if confirmed_endpoint == Some(url) => Ok(()),
        _ => Err(io::Error::other(
            "Confirm this exact private HTTP endpoint before connecting",
        )),
    }
}

#[cfg(test)]
fn check_response(status: StatusCode) -> io::Result<()> {
    if status.is_redirection() {
        return Err(io::Error::other(
            "Seerr redirects require configuring the destination explicitly",
        ));
    }
    Ok(())
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn dns_failure_and_mixed_answers_fail_closed_regardless_of_order() {
        let private = "192.168.10.8:5055".parse().unwrap();
        let public = "[2606:4700:4700::1111]:5055".parse().unwrap();
        assert!(pin_addresses(&[]).is_err());
        assert!(pin_addresses(&[private, public]).is_err());
        assert!(pin_addresses(&[public, private]).is_err());
        assert!(pin_addresses(&["[::ffff:8.8.8.8]:5055".parse().unwrap()]).is_err());
        assert_eq!(pin_addresses(&[private]).unwrap(), private);
    }

    #[test]
    fn reconnect_revalidates_dns_and_connects_to_the_pinned_peer() {
        tauri::async_runtime::block_on(async {
            let listener = tokio::net::TcpListener::bind("127.0.0.1:0").await.unwrap();
            let private = listener.local_addr().unwrap();
            let endpoint = Url::parse(&format!("http://seerr.test:{}", private.port())).unwrap();
            let public = SocketAddr::new("1.1.1.1".parse().unwrap(), private.port());
            let stream =
                connect_confirmed_http(&endpoint, Some(&endpoint), async { Ok(vec![private]) })
                    .await
                    .unwrap();
            assert_eq!(stream.peer_addr().unwrap(), private);
            drop(stream);
            for answers in [vec![public], vec![private, public]] {
                assert!(
                    connect_confirmed_http(&endpoint, Some(&endpoint), async { Ok(answers) })
                        .await
                        .is_err()
                );
            }
        });
    }

    #[test]
    fn endpoint_changes_need_consent_and_redirects_are_never_followed() {
        let secure = Url::parse("https://seerr.example.test/").unwrap();
        let endpoint = Url::parse("http://seerr.home.test:5055/").unwrap();
        let changed = endpoint.join("requests/").unwrap();
        assert!(validate_endpoint(&secure, None).is_ok());
        assert!(validate_endpoint(&endpoint, None).is_err());
        assert!(validate_endpoint(&endpoint, Some(&endpoint)).is_ok());
        assert!(validate_endpoint(&changed, Some(&endpoint)).is_err());
        assert!(check_response(StatusCode::TEMPORARY_REDIRECT).is_err());
        assert!(check_response(StatusCode::FOUND).is_err());
        assert!(check_response(StatusCode::OK).is_ok());
    }

    #[test]
    fn entered_endpoints_are_assessed_without_contacting_them() {
        assert_eq!(
            assess(" seerr.example.test "),
            Assessment::Secure {
                endpoint: "https://seerr.example.test/".into()
            }
        );
        assert_eq!(
            assess("http://192.168.10.8:5055"),
            Assessment::PrivateHttp {
                endpoint: "http://192.168.10.8:5055/".into(),
                resolves: false
            }
        );
        assert_eq!(
            assess("http://seerr.home.arpa:5055/"),
            Assessment::PrivateHttp {
                endpoint: "http://seerr.home.arpa:5055/".into(),
                resolves: true
            }
        );
        assert_eq!(
            assess("http://[fd00::8]:5055"),
            Assessment::PrivateHttp {
                endpoint: "http://[fd00::8]:5055/".into(),
                resolves: false
            }
        );
        for (input, reason) in [
            ("http://8.8.8.8:5055", "publicHttp"),
            ("ftp://seerr.example.test", "scheme"),
            ("https://user:secret@seerr.example.test", "invalid"),
            ("https://seerr.example.test/?token=1", "invalid"),
            ("http://", "invalid"),
            ("", "invalid"),
        ] {
            assert_eq!(assess(input), Assessment::Rejected { reason }, "{input}");
        }
    }
}
