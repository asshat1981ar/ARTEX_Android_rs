use jni::{objects::{JClass, JString}, sys::jstring, JNIEnv};
use serde_json::{json, Value};
use std::time::Duration;
use url::Url;

fn request(base: &str, token: &str, path: &str, body: &str) -> Result<Value, String> {
    let base = Url::parse(base).map_err(|_| "Invalid server URL")?;
    if base.scheme() != "https" || base.host_str().is_none() || !base.username().is_empty() || base.password().is_some() || base.query().is_some() || base.fragment().is_some() || base.path() != "/" {
        return Err("Use an HTTPS server origin without a path or credentials".into());
    }
    if !path.starts_with("/api/") || path.contains("..") || path.contains('?') || path.contains('#') { return Err("Invalid API path".into()); }
    let url = base.join(path).map_err(|_| "Invalid API path")?;
    if url.origin() != base.origin() { return Err("Invalid API origin".into()); }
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

#[no_mangle]
pub extern "system" fn Java_org_artex_mobile_NativeApi_request(mut env: JNIEnv, _: JClass, base: JString, token: JString, path: JString, body: JString) -> jstring {
    let value = (|| -> Result<Value, String> {
        let base: String = env.get_string(&base).map_err(|_| "Invalid input")?.into();
        let token: String = env.get_string(&token).map_err(|_| "Invalid input")?.into();
        let path: String = env.get_string(&path).map_err(|_| "Invalid input")?.into();
        let body: String = env.get_string(&body).map_err(|_| "Invalid input")?.into();
        request(&base, &token, &path, &body)
    })();
    let result = match value { Ok(data) => if data.is_array() { json!({"data": {"items": data}}) } else { json!({"data": data}) }, Err(error) => json!({"error": error}) };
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
}
