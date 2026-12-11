// The LAN transport policy is exercised independently before the Stage 4 adapter uses it.
#![cfg(test)]

use std::{
    future::Future,
    io,
    net::{IpAddr, SocketAddr},
};

use reqwest::{StatusCode, Url};
use tokio::net::TcpStream;

fn private_address(ip: IpAddr) -> bool {
    match ip.to_canonical() {
        IpAddr::V4(ip) => ip.is_private() || ip.is_loopback(),
        IpAddr::V6(ip) => ip.is_unique_local() || ip.is_loopback(),
    }
}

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

fn check_response(status: StatusCode) -> io::Result<()> {
    if status.is_redirection() {
        return Err(io::Error::other(
            "Seerr redirects require configuring the destination explicitly",
        ));
    }
    Ok(())
}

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
