/**
 * 1.3.4 文件转换与在线预览：有界异步 LibreOffice 转换、PDF 校验与缓存、Markdown 安全数据通路。
 *
 * <p>预览权限完全复用资源模块的可见性判定；转换在独立有界线程池中执行，
 * 不占用 Web 请求线程，失败时保留原文件下载能力。</p>
 */
package com.spm.preview;
