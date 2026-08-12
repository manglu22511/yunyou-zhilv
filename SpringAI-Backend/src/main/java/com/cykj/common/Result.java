package com.cykj.common;

import lombok.Data;

/**
 * 统一响应体
 *
 * <p>所有 Controller 接口的返回类型，前端 axios 响应拦截器执行 return response.data 后，
 * 拿到的就是此对象的 JSON 序列化结果 { code, msg, data }。
 *
 * <p>使用示例：
 * <pre>
 * // 成功：返回数据
 * return Result.success(userVO);
 *
 * // 成功：返回自定义消息 + 数据
 * return Result.success("会话已删除", null);
 *
 * // 失败：返回错误码和消息
 * return Result.error(404, "用户不存在");
 * </pre>
 *
 * @param <T> data 字段的泛型类型
 */
@Data
public class Result<T> {

    /** 状态码：200 表示成功，4xx 表示客户端错误，5xx 表示服务端错误 */
    private Integer code;

    /** 提示信息，成功时默认"操作成功"，失败时为具体错误描述 */
    private String msg;

    /** 响应数据，失败时为 null */
    private T data;

    /**
     * 构造成功响应（默认消息"操作成功"）
     *
     * @param data 响应数据
     * @param <T>  数据类型
     * @return 成功的 Result 对象
     */
    public static <T> Result<T> success(T data) {
        Result<T> r = new Result<>();
        r.setCode(200);
        r.setMsg("操作成功");
        r.setData(data);
        return r;
    }

    /**
     * 构造成功响应（自定义消息）
     *
     * @param msg  自定义提示消息
     * @param data 响应数据
     * @param <T>  数据类型
     * @return 成功的 Result 对象
     */
    public static <T> Result<T> success(String msg, T data) {
        Result<T> r = new Result<>();
        r.setCode(200);
        r.setMsg(msg);
        r.setData(data);
        return r;
    }

    /**
     * 构造失败响应
     *
     * @param code 错误码（HTTP 状态码风格）
     * @param msg  错误描述
     * @param <T>  数据类型
     * @return 失败的 Result 对象（data 为 null）
     */
    public static <T> Result<T> error(int code, String msg) {
        Result<T> r = new Result<>();
        r.setCode(code);
        r.setMsg(msg);
        r.setData(null);
        return r;
    }
}
