package io.geekidea.boot.jt8082.service;

import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import io.geekidea.boot.jt8082.domain.BindCodeLogsDO;
import io.geekidea.boot.jt8082.mapper.BindCodeLogsMapper;
import org.springframework.stereotype.Service;

/**
 * BindLog MP ServiceImpl
 */
@Service
public class BindCodeLogsServiceImpl extends ServiceImpl<BindCodeLogsMapper, BindCodeLogsDO> implements BindCodeLogsService {
}
