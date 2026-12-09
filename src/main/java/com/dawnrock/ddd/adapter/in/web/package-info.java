/**
 * Adaptador de entrada web: las pantallas Thymeleaf con Bootstrap, htmx y Motion, y el acceso por formulario.
 * Hay un controlador por caso de uso ({@code AccountListController}, {@code DepositWebController}…), con sus
 * formularios y vistas; cada uno usa solo los puertos de entrada que necesita. Depende de Spring MVC y de
 * {@code application}, y nadie fuera de {@code adapter.in} depende de él.
 */
package com.dawnrock.ddd.adapter.in.web;
