fn main() {
    println!("cargo:rerun-if-changed=icons");
    let path =
        std::path::PathBuf::from(std::env::var_os("OUT_DIR").unwrap()).join("icons.gresource");
    assert!(std::process::Command::new("glib-compile-resources")
        .current_dir("icons")
        .arg("icons.xml")
        .arg("--target")
        .arg(path)
        .status()
        .unwrap()
        .success());
}
