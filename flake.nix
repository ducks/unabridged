{
  inputs.nixpkgs.url = "github:NixOS/nixpkgs/nixos-26.05";
  outputs = { nixpkgs, ... }:
    let
      system = "x86_64-linux";
      pkgs = import nixpkgs {
        inherit system;
        config = { allowUnfree = true; android_sdk.accept_license = true; };
      };
      sdk = (pkgs.androidenv.composeAndroidPackages {
        platformVersions = [ "36" ];
        buildToolsVersions = [ "36.0.0" ];
      }).androidsdk;
      home = "${sdk}/libexec/android-sdk";
    in {
      devShells.${system}.default = pkgs.mkShell {
        packages = [ sdk pkgs.jdk21 pkgs.gnumake pkgs.android-tools pkgs.ffmpeg ];
        JAVA_HOME = pkgs.jdk21.home;
        ANDROID_HOME = home;
        ANDROID_SDK_ROOT = home;
        GRADLE_OPTS = "-Dorg.gradle.project.android.aapt2FromMavenOverride=${home}/build-tools/36.0.0/aapt2";
      };
    };
}
