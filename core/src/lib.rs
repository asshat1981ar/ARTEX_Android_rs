use jni::{objects::{JClass, JString}, sys::jstring, JNIEnv};
use serde_json::{json, Value};
use std::time::Duration;
use url::Url;

fn api_url(base: &str, path: &str) -> Result<Url, String> {
    let base = Url::parse(base).map_err(|_| "Invalid server URL")?;
    if base.scheme() != "https" || base.host_str().is_none() || !base.username().is_empty() || base.password().is_some() || base.query().is_some() || base.fragment().is_some() || base.path() != "/" {
        return Err("Use an HTTPS server origin without a path or credentials".into());
    }
    if !path.starts_with("/api/") || path.split('?').next().unwrap_or("").contains("..") || path.contains('#') { return Err("Invalid API path".into()); }
    let url = base.join(path).map_err(|_| "Invalid API path")?;
    if url.origin() != base.origin() || !url.path().starts_with("/api/") { return Err("Invalid API path".into()); }
    Ok(url)
}

fn request(base: &str, token: &str, path: &str, body: &str) -> Result<Value, String> {
    send_request(api_url(base, path)?, token, body)
}

fn send_request(url: Url, token: &str, body: &str) -> Result<Value, String> {
    let agent = ureq::AgentBuilder::new().redirects(0).timeout(Duration::from_secs(20)).build();
    let mut req = if body.is_empty() { agent.get(url.as_str()) } else { agent.post(url.as_str()) };
    if !token.is_empty() { req = req.set("Authorization", &format!("Bearer {token}")); }
    let result = if body.is_empty() { req.call() } else {
        let parsed: Value = serde_json::from_str(body).map_err(|_| "Invalid request body")?;
        req.send_json(parsed)
    };
    let response = result.map_err(|e| match e { ureq::Error::Status(code, _) => format!("Server returned HTTP {code}"), _ => "Could not connect to server".into() })?;
    response.into_json().map_err(|_| "Invalid server response".into())
}

fn bridge_result(value: Result<Value, String>) -> Value {
    match value { Ok(data) => if data.is_array() { json!({"data": {"items": data}}) } else { json!({"data": data}) }, Err(error) => json!({"error": error}) }
}

#[no_mangle]
pub extern "system" fn Java_org_artex_mobile_NativeApi_request(mut env: JNIEnv, _: JClass, base: JString, token: JString, path: JString, body: JString) -> jstring {
    let value = (|| -> Result<Value, String> {
        let base: String = env.get_string(&base).map_err(|_| "Invalid input")?.into();
        let token: String = env.get_string(&token).map_err(|_| "Invalid input")?.into();
        let path: String = env.get_string(&path).map_err(|_| "Invalid input")?.into();
        let body: String = env.get_string(&body).map_err(|_| "Invalid input")?.into();
        request(&base, &token, &path, &body)
    })();
    let result = bridge_result(value);
    env.new_string(result.to_string()).expect("JNI string allocation").into_raw()
}

#[cfg(test)]
mod tests {
    use super::*;
    #[test] fn refuses_insecure_and_non_origin_urls() {
        for url in ["http://example.com", "https://user@example.com", "https://example.com/path", "https://example.com/?x=1"] {
            assert!(request(url, "secret", "/api/tasks", "").is_err());
        }
    }
    #[test] fn refuses_escape_paths() {
        assert!(request("https://example.com", "", "//evil.example/api/tasks", "").is_err());
        assert!(request("https://example.com", "", "/api/../private", "").is_err());
    }
    #[test] fn wraps_upstream_list_and_error_for_android() {
        assert_eq!(bridge_result(Ok(json!([{"finding_id":"1"}]))), json!({"data":{"items":[{"finding_id":"1"}]}}));
        assert_eq!(bridge_result(Ok(json!({"pending":[]}))), json!({"data":{"pending":[]}}));
        assert_eq!(bridge_result(Err("Server returned HTTP 401".into())), json!({"error":"Server returned HTTP 401"}));
    }
    #[test] fn permits_pagination_queries_but_not_path_traversal() {
        let url = api_url("https://example.com", "/api/exploration/findings?page=2&limit=20").unwrap();
        assert_eq!(url.query(), Some("page=2&limit=20"));
        assert!(api_url("https://example.com", "/api/%2e%2e/private").is_err());
        assert!(api_url("https://example.com", "/api/tasks#fragment").is_err());
    }
    #[test] fn sends_bearer_json_and_preserves_response_shapes() {
        use std::io::{Read, Write};
        use std::net::TcpListener;
        use std::thread;
        let listener = TcpListener::bind("127.0.0.1:0").unwrap();
        let address = listener.local_addr().unwrap();
        let server = thread::spawn(move || {
            let (mut socket, _) = listener.accept().unwrap();
            socket.set_read_timeout(Some(Duration::from_secs(5))).unwrap();
            let mut bytes = Vec::new();
            let mut chunk = [0; 4096];
            loop {
                let n = socket.read(&mut chunk).unwrap();
                assert_ne!(n, 0);
                bytes.extend_from_slice(&chunk[..n]);
                let request = String::from_utf8_lossy(&bytes);
                if request.contains("\r\n\r\n") && request.contains("{\"decision\":\"allowed\"}") { break; }
            }
            let text = String::from_utf8(bytes).unwrap();
            assert!(text.starts_with("POST /api/intercept/pending/42/decide HTTP/1.1\r\n"));
            assert!(text.to_ascii_lowercase().contains("authorization: bearer token123\r\n"));
            let body = r#"{"ok":true}"#;
            write!(socket, "HTTP/1.1 200 OK\r\nContent-Type: application/json\r\nContent-Length: {}\r\nConnection: close\r\n\r\n{}", body.len(), body).unwrap();
        });
        let url = Url::parse(&format!("http://{address}/api/intercept/pending/42/decide")).unwrap();
        let value = send_request(url, "token123", r#"{"decision":"allowed"}"#).unwrap();
        assert_eq!(value, json!({"ok":true}));
        server.join().unwrap();
    }

}
