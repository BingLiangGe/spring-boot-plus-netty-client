package io.geekidea.boot.jt8082.service;

import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import io.geekidea.boot.jt8082.domain.ContainerDO;
import io.geekidea.boot.jt8082.mapper.ContainerMapper;
import org.springframework.stereotype.Service;

/**
 * Container MP ServiceImpl（继承 ServiceImpl 才有 saveBatch）
 */
@Service
public class ContainerServiceImpl extends ServiceImpl<ContainerMapper, ContainerDO> implements ContainerService {
}
