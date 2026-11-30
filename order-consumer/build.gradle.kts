plugins {
    id("org.springframework.boot")
}

dependencies {
    implementation(project(":common"))
    runtimeOnly("com.mysql:mysql-connector-j")

    testImplementation("org.springframework.boot:spring-boot-starter-test")
    testRuntimeOnly("org.junit.platform:junit-platform-launcher")
}
