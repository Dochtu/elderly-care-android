package com.virhuman.testsdk.net;

public final class LoginModels {
    private LoginModels() {
    }

    public static final class LoginResult {
        public int code;
        public String msg;
        public String message;
        public LoginData data;

        public String bestMessage() {
            if (message != null && !message.trim().isEmpty())
                return message;
            if (msg != null && !msg.trim().isEmpty())
                return msg;
            return null;
        }
    }

    public static final class LoginData {
        public String token;
        public Integer expireIn;
        // 顶层字段（后端在 data 下直接返回，Java 后端使用的数字型主键）
        public int id;
        public String userId; // 业务用户ID（字符串，如 "usr_vh_28"）
        public String account;
        public String username;
        public String phone;
        public String realname;
        public String avatar;
        public String role;
        // 嵌套的 user 对象（兼容旧格式/部分接口仍返回嵌套结构）
        public User user;

        public static class User {
            public int id;
            public String userId; // 业务用户ID（字符串）
            public String account;
            public String username;
            public String phone;
            public String realname;
            public String avatar;
            public String role;
        }
    }

    public static final class SendSmsResult {
        public int code;
        public String msg;
        public String message;
        public SendSmsData data;

        public String bestMessage() {
            if (message != null && !message.trim().isEmpty())
                return message;
            if (msg != null && !msg.trim().isEmpty())
                return msg;
            if (data != null && data.expireIn != null)
                return "验证码已发送，" + data.expireIn + "秒内有效";
            return null;
        }
    }

    public static final class SendSmsData {
        public Integer expireIn;
    }
}
