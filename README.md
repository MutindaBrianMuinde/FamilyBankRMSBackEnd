# EMT_Reconciliaion Installation Guide

## Requirements
1. Java 21
2. Python 3+

## Installation
1. Get in the project directory
2. Run :
     ```bash
       ./gradlew bootjar
      ```
3. The above command will create a jar file in **{project-dir}/build/libs/emt-recon-server.jar**
4. Transfer the code to the directory you want to install the application
5. Run the file **install.sh** i.e:
    ```bash
   ./install.sh
   ```
6. Copy the application.properties and application.yml files to the current directory
7. Run:
    ```bash
   nohup java -jar emt-recon-server.jar &
    ```
   to start the application.
 
---
8. Testing APIs

Use Swagger UI or `curl` to test the APIs.
You can access the endpoints at

 ```swagger 
 http://localhost:3324/swagger-ui/index.html
 ```

---