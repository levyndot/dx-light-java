package fr.levente.dxlight.system;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class LaunchCommandTest {

    @Test
    void lanceParJavaw_relanceLeJarSansInterface() {
        assertThat(LaunchCommand.build("C:\\Program Files\\Java\\jdk-21\\bin\\javaw.exe",
                "C:\\dev\\projects\\dx-light-java\\target\\dx-light.jar"))
                .contains(new LaunchCommand("C:\\Program Files\\Java\\jdk-21\\bin\\javaw.exe",
                        "-jar \"C:\\dev\\projects\\dx-light-java\\target\\dx-light.jar\" --no-ui",
                        "C:\\dev\\projects\\dx-light-java\\target"));
    }

    @Test
    void lanceParJava_utiliseJavawPourNePasOuvrirDeConsole() {
        assertThat(LaunchCommand.build("C:\\jdk\\bin\\java.exe", "C:\\app\\dx-light.jar"))
                .map(LaunchCommand::commandLine)
                .contains("\"C:\\jdk\\bin\\javaw.exe\" -jar \"C:\\app\\dx-light.jar\" --no-ui");
    }

    @Test
    void lanceParLExe_relanceLExe() {
        assertThat(LaunchCommand.build("C:\\Apps\\DX Light Java\\DX Light Java.exe", "C:\\Apps\\DX Light Java\\app\\dx-light.jar"))
                .contains(new LaunchCommand("C:\\Apps\\DX Light Java\\DX Light Java.exe", "--no-ui", "C:\\Apps\\DX Light Java"));
    }

    @Test
    void lanceDepuisLIde_pasDeCommande() {
        assertThat(LaunchCommand.build("C:\\jdk\\bin\\java.exe", "C:\\dev\\projects\\dx-light-java\\target\\classes")).isEmpty();
        assertThat(LaunchCommand.build(null, null)).isEmpty();
    }
}
